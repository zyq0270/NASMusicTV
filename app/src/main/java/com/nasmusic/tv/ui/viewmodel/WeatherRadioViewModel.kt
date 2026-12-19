package com.nasmusic.tv.ui.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.nasmusic.tv.NasMusicApp
import com.nasmusic.tv.R
import com.nasmusic.tv.backend.network.NetworkMusicManager
import com.nasmusic.tv.backend.weather.WeatherApi
import com.nasmusic.tv.backend.weather.WeatherRadioManager
import com.nasmusic.tv.data.model.Song
import com.nasmusic.tv.data.model.WeatherData
import com.nasmusic.tv.data.model.WeatherForecast
import com.nasmusic.tv.data.model.WeatherMood
import com.nasmusic.tv.data.model.WeatherRadioQueue
import com.nasmusic.tv.player.PlayerManager
import com.nasmusic.tv.util.AppLog
import com.nasmusic.tv.util.rethrowIfCancellation
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * 天气电台域 ViewModel（R-1 拆分自 MainViewModel）。
 *
 * 关键语义（W0 冻结）：[weatherRadioManager] 为 **可空延迟创建**——
 * 无 NAS 连接时不实例化（天气电台允许在无后端时工作），不得改为构造期固定依赖。
 */
class WeatherRadioViewModel(
    app: Application,
    private val playerManager: PlayerManager,
    private val networkMusicManager: NetworkMusicManager
) : AndroidViewModel(app) {

    private val nasMusicApp = app as NasMusicApp
    private val backendRegistry = nasMusicApp.backendRegistry
    private val prefs = nasMusicApp.appPreferences

    val weatherApi = WeatherApi(app)
    var weatherRadioManager: WeatherRadioManager? = null
        private set

    private val _weatherData = MutableStateFlow<WeatherData?>(null)
    val weatherData: StateFlow<WeatherData?> = _weatherData.asStateFlow()

    private val _weatherRadioQueue = MutableStateFlow<WeatherRadioQueue?>(null)
    val weatherRadioQueue: StateFlow<WeatherRadioQueue?> = _weatherRadioQueue.asStateFlow()

    private val _currentWeatherMood = MutableStateFlow(WeatherMood.SUNNY)
    val currentWeatherMood: StateFlow<WeatherMood> = _currentWeatherMood.asStateFlow()

    private val _weatherLoading = MutableStateFlow(false)
    val weatherLoading: StateFlow<Boolean> = _weatherLoading.asStateFlow()

    private val _weatherError = MutableStateFlow<String?>(null)
    val weatherError: StateFlow<String?> = _weatherError.asStateFlow()

    private val _weatherForecast = MutableStateFlow<List<WeatherForecast>>(emptyList())
    val weatherForecast: StateFlow<List<WeatherForecast>> = _weatherForecast.asStateFlow()

    private val _weatherIconCode = MutableStateFlow<String?>(null)
    val weatherIconCode: StateFlow<String?> = _weatherIconCode.asStateFlow()

    /** 天气电台「换一批」已展示歌曲（歌手, 歌名）集合：跨构建去重，mood 变化时重置 */
    private val weatherSeenKeys = mutableSetOf<Pair<String, String>>()

    /**
     * [weatherSeenKeys] 的互斥锁（M33）。
     *
     * `fetchWeather` / `switchWeatherMood` / `loadRadioForDefaultMood` **三条协程**都会
     * `clear()` 这个普通 `MutableSet` 并在构建电台时读取它，而构建过程本身会 `add`
     * （`pickBestFreshBatch` 边挑边记）。裸 `MutableSet` 并发读写下
     * ① 会抛 `ConcurrentModificationException`；② 一次仍在飞的旧构建会把刚 clear 的集合
     * 重新写脏、并把旧 mood 的队列覆盖到 `_weatherRadioQueue` 上。
     * ⇒ 集合访问串行化（本锁）+ 队列写入按 [moodGeneration] 校验世代。
     */
    private val weatherSeenMutex = Mutex()

    /** mood 世代号（M33）：每次清空/重建 +1，旧世代的构建结果不得写回 */
    private var moodGeneration = 0

    /**
     * P2 修复（2026-11-22）：取 Manager 时刷新 NAS 适配器。
     * 保留 W0「可空延迟创建」语义（不在构造期固定依赖，无 NAS 也能工作），
     * 但每次构建前都把实时 adapter 注入——首次进首页未连 NAS（构造时 null）、
     * 之后连上也能补回 NAS 段，不再固化成空。
     */
    private fun weatherRadioManagerRefreshed(): WeatherRadioManager {
        val adapter = backendRegistry.getAdapter()
        return (weatherRadioManager ?: WeatherRadioManager(adapter, networkMusicManager).also {
            weatherRadioManager = it
        }).also { it.updateAdapter(adapter) }
    }

    /** 换一批统一逻辑的参数（与 MainViewModel.pickBestFreshBatch 对齐） */
    private val maxShuffleAttemptsPerClick = 6
    private val minNewResultsForShuffle = 5

    /**
     * 开启一轮新的「mood 上下文」：清空已见集合并把世代号 +1。
     *
     * @return 本轮世代号；构建结束后用它校验「结果是否还值得写回」
     */
    private suspend fun startNewMoodGeneration(): Int = weatherSeenMutex.withLock {
        weatherSeenKeys.clear()
        ++moodGeneration
    }

    // P2 修复（2026-11-22）：fetch 代数。每次进首页都会 fetchWeather，多次并发时旧请求
    // 的天气/预报/错误态不得覆盖新请求的结果（队列写回另有 moodGeneration 守卫，两者独立）。
    private var weatherFetchGeneration = 0

    /**
     * 获取当前天气并构建天气电台
     */
    fun fetchWeather() {
        val fetchGen = ++weatherFetchGeneration
        viewModelScope.launch {
            _weatherLoading.value = true
            _weatherError.value = null
            try {
                val apiKey = prefs.weather.getWeatherApiKeySync()
                val tencentKey = prefs.weather.getTencentMapKeySync().ifBlank { null }
                val weather = weatherApi.fetchCurrentWeather(
                    openWeatherMapApiKey = apiKey.ifBlank { null },
                    tencentMapKey = tencentKey
                )
                if (fetchGen != weatherFetchGeneration) return@launch
                if (weather != null) {
                    _weatherData.value = weather
                    // 获取天气图标代码（从 OpenWeatherMap）
                    _weatherIconCode.value = null // 由 Open-Meteo 数据时无图标

                    // 获取天气预报（需要 API Key）
                    if (apiKey.isNotBlank()) {
                        val forecast = weatherApi.fetchForecast(apiKey.ifBlank { null }, tencentKey)
                        if (fetchGen == weatherFetchGeneration) _weatherForecast.value = forecast
                    }

                    // 延迟初始化 + 适配器实时刷新（见 weatherRadioManagerRefreshed）
                    val mgr = weatherRadioManagerRefreshed()
                    // 天气变化 = 新上下文，重置电台已见集合（跨构建去重从头开始）
                    val generation = startNewMoodGeneration()
                    val queue = buildWeatherRadioDeduped(mgr, WeatherMood.fromWeather(weather), weather)
                    // M33：期间 mood 又被切走 ⇒ 本次结果作废，不得覆盖新队列
                    if (generation == moodGeneration) {
                        _weatherRadioQueue.value = queue
                        _currentWeatherMood.value = queue.mood
                    }
                } else {
                    _weatherError.value = if (apiKey.isBlank()) {
                        getApplication<Application>().getString(R.string.weather_error_no_api_key)
                    } else {
                        getApplication<Application>().getString(R.string.weather_error_check_network)
                    }
                    // 即使天气获取失败，仍按默认心情（阳光）加载歌曲
                    loadRadioForDefaultMood()
                }
            } catch (e: Exception) {
                e.rethrowIfCancellation()
                AppLog.e("WeatherRadioViewModel", "fetchWeather failed", e)
                if (fetchGen == weatherFetchGeneration) {
                    _weatherError.value = getApplication<Application>().getString(R.string.weather_fetch_failed, e.message?.take(50) ?: "")
                    // 即使天气获取失败，仍按默认心情（阳光）加载歌曲
                    loadRadioForDefaultMood()
                }
            } finally {
                if (fetchGen == weatherFetchGeneration) _weatherLoading.value = false
            }
        }
    }

    /**
     * 切换天气电台 mood
     */
    fun switchWeatherMood(mood: WeatherMood) {
        if (_currentWeatherMood.value == mood) return
        _currentWeatherMood.value = mood
        viewModelScope.launch {
            _weatherLoading.value = true
            try {
                // mood 变化 = 新上下文，重置电台已见集合（跨构建去重从头开始）
                val generation = startNewMoodGeneration()
                // 延迟初始化 + 适配器实时刷新（见 weatherRadioManagerRefreshed）
                val mgr = weatherRadioManagerRefreshed()
                val queue = buildWeatherRadioDeduped(mgr, mood, _weatherData.value)
                // M33：世代校验（连点两个 mood 时，先发的构建不得覆盖后发的结果）
                if (generation == moodGeneration) _weatherRadioQueue.value = queue
            } catch (e: Exception) {
                e.rethrowIfCancellation()
                AppLog.e("WeatherRadioViewModel", "switchWeatherMood failed", e)
                _weatherError.value = getApplication<Application>().getString(R.string.weather_switch_mood_error, e.message?.take(50))
            } finally {
                _weatherLoading.value = false
            }
        }
    }

    /**
     * 「换一批」：按**当前 mood** 重新生成队列（审查 M11）。
     *
     * 与 [switchWeatherMood] 的区别：不因 mood 相同而早退，也不清空已见集合
     * （保留跨构建去重，反复换一批仍只出新歌）；只递增世代号作废在途旧构建。
     */
    fun refreshWeatherMood() {
        val mood = _currentWeatherMood.value
        viewModelScope.launch {
            _weatherLoading.value = true
            try {
                // 与 startNewMoodGeneration 同在主线程；这里只 +1 作废旧结果、不清空 seenKeys
                val generation = ++moodGeneration
                val mgr = weatherRadioManagerRefreshed()
                val queue = buildWeatherRadioDeduped(mgr, mood, _weatherData.value)
                if (generation == moodGeneration) _weatherRadioQueue.value = queue
            } catch (e: Exception) {
                e.rethrowIfCancellation()
                AppLog.e("WeatherRadioViewModel", "refreshWeatherMood failed", e)
                _weatherError.value = getApplication<Application>().getString(
                    R.string.weather_switch_mood_error, e.message?.take(50)
                )
            } finally {
                _weatherLoading.value = false
            }
        }
    }

    /**
     * 构建天气电台并跨构建去重（「换一批」）。
     *
     * 每次候选都重新构建一次电台（NAS 匹配与网络搜索结果已打乱，故每次基础集合不同），
     * 在多个候选中挑选新歌最多的展示，保证同一 mood 下反复「换一批」只出新歌。
     *
     * mood 变化（新上下文）时调用方负责清空 [weatherSeenKeys]。
     */
    private suspend fun buildWeatherRadioDeduped(
        mgr: WeatherRadioManager,
        mood: WeatherMood,
        weather: WeatherData?
    ): WeatherRadioQueue {
        // M33：`pickBestFreshBatch` 会**边挑边写** seenKeys ⇒ 必须在锁内跑，
        // 否则与并发的 clear() 交错会抛 ConcurrentModificationException。
        val (chosen, shown) = weatherSeenMutex.withLock {
            pickBestFreshBatch(
                seenKeys = weatherSeenKeys,
                produce = { mgr.buildRadioWithMood(mood, weather) },
                songsOf = { it.songs }
            )
        }
        return chosen.copy(songs = shown)
    }

    /**
     * 天气获取失败时，按默认心情（阳光）加载歌曲。
     */
    private fun loadRadioForDefaultMood() {
        viewModelScope.launch {
            try {
                val generation = startNewMoodGeneration()
                val mgr = weatherRadioManagerRefreshed()
                // 天气获取失败也走同一套跨构建去重：反复「换一批」仍只出新歌
                val queue = buildWeatherRadioDeduped(mgr, WeatherMood.SUNNY, null)
                if (generation == moodGeneration) {
                    _weatherRadioQueue.value = queue
                    _currentWeatherMood.value = queue.mood
                }
            } catch (e: Exception) {
                e.rethrowIfCancellation()
                AppLog.e("WeatherRadioViewModel", "loadRadioForDefaultMood failed", e)
            }
        }
    }

    /**
     * 统一的「换一批」核心逻辑（从 MainViewModel 迁入，天气电台场景专用）。
     * 语义与 MainViewModel.pickBestFreshBatch 一致：反复调用 produce 生成候选（最多
     * [maxShuffleAttemptsPerClick] 次），过滤已见歌曲，返回新歌最多的候选；已见集合
     * 饱和时清空从头再来。M-9 硬上限 4000 防集合无限增长。
     */
    private suspend fun <T> pickBestFreshBatch(
        seenKeys: MutableSet<Pair<String, String>>,
        maxAttempts: Int = maxShuffleAttemptsPerClick,
        minNewResults: Int = minNewResultsForShuffle,
        produce: suspend () -> T,
        songsOf: (T) -> List<Song>
    ): Pair<T, List<Song>> {
        var best: T? = null
        var bestFresh: List<Song> = emptyList()
        var attempts = 0
        while (attempts < maxAttempts) {
            attempts++
            val candidate = produce()
            val fresh = songsOf(candidate).filterNot { (it.artist.trim() to it.title.trim()) in seenKeys }
            if (fresh.size > bestFresh.size) {
                best = candidate
                bestFresh = fresh
            }
            if (fresh.size >= minNewResults) break
        }
        val chosen = best
        val result = if (chosen == null || bestFresh.isEmpty()) {
            // 所有候选都没有新歌：已见集合饱和，从头再来一批
            seenKeys.clear()
            val freshProduce = produce()
            freshProduce to songsOf(freshProduce)
        } else {
            chosen to bestFresh
        }
        // 修复（M-9）：硬上限防长期挂机场景集合无限增长
        if (seenKeys.size >= 4000) seenKeys.clear()
        result.second.forEach { seenKeys.add(it.artist.trim() to it.title.trim()) }
        return result
    }
}
