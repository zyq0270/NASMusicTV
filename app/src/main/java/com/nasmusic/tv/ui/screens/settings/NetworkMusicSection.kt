package com.nasmusic.tv.ui.screens.settings

import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Text
import com.nasmusic.tv.R
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Settings
import com.nasmusic.tv.ui.theme.FontSize
import com.nasmusic.tv.ui.theme.NasMusicColors
import com.nasmusic.tv.ui.theme.FlatIconSize
import com.nasmusic.tv.ui.theme.FlatSpace

/**
 * 网络音乐设置分区状态（Meting/MV/歌词端点/天气 Key/网络测试状态）。
 *
 * ⚠️ v2.39.8：**不再含 `jamendoClientId`** —— Jamendo 已独立成「音乐来源」卡⑤，
 * 开关与 Client ID 都在那张卡里（用户 2026-10-28：「Jamendo 应该独立」）。
 * ⛔ 不要再把它加回来：同一份凭据出现在两个分区，就是「同一件事两个入口」。
 */
data class NetworkMusicSettingsState(
    val metingApiBaseUrl: String,
    val mvApiBaseUrl: String,
    val lyricsKugouBaseUrl: String,
    val lyricsNeteaseBaseUrl: String,
    val weatherApiKey: String,
    /** 腾讯位置服务 WebService key（可选；留空则用 ip.sb 定位） */
    val tencentMapKey: String,
    val isNetworkTesting: Boolean,
    val networkTestStatus: String,
)

/** 网络音乐设置分区动作（URL 编辑对话框由宿主持有） */
data class NetworkMusicSettingsActions(
    val onChangeMetingApiBaseUrl: ((String) -> Unit)?,
    val onChangeMvApiBaseUrl: ((String) -> Unit)?,
    val onChangeLyricsKugouBaseUrl: ((String) -> Unit)?,
    val onChangeLyricsNeteaseBaseUrl: ((String) -> Unit)?,
    val onChangeWeatherApiKey: ((String) -> Unit)?,
    val onChangeTencentMapKey: ((String) -> Unit)?,
    val onRunNetworkTest: () -> Unit,
)

/** URL 编辑对话框触发回调（对话框本体保持在 SettingsScreen，避免状态重复） */
data class NetworkMusicDialogActions(
    val onShowMetingUrlDialog: () -> Unit,
    val onShowMvUrlDialog: () -> Unit,
    val onShowLyricsKugouDialog: () -> Unit,
    val onShowLyricsNeteaseDialog: () -> Unit,
    val onShowWeatherApiKeyDialog: () -> Unit,
    val onShowTencentMapKeyDialog: () -> Unit,
)

/**
 * 网络音乐设置分区（原 SettingsScreen NETWORK 分支，逻辑逐行搬迁；五卡构成见方案 §3.2 / Task 8）。
 *
 * ⚠️ Task 8 把原 5 处裸 `Text` 标题换成 `SettingsGroupCard` 卡片头（方案 §5.1 要求的
 * 「消灭 NETWORK tab 的裸 Text 特例」）：`settings_network_search` / `settings_jamendo_client_id` /
 * `settings_mv_api_url` / `settings_lyrics_endpoint` / `settings_weather_api_key` 五个标题
 * **不再单独渲染**（同名信息由卡片头承担）；其下的说明文字按「卡内排布逐行不动」
 * 原样留在卡内（合并进卡片 `description` 是 T14 的事）。
 * ⚠️ Jamendo Client ID 与 Meting 端点同属「音乐搜索端点」卡（方案 §3.2），两块之间保留
 * 16dp 分隔（原为 24dp 块间 Spacer，卡间距已由 `SettingsGroupCard` 承担）。
 * ⚠️ 各块的 `if (actions.onChangeXxx != null)` 条件渲染**原样保留**（未改成 `enabled = false`）。
 */
@Composable
internal fun NetworkMusicSection(
    state: NetworkMusicSettingsState,
    actions: NetworkMusicSettingsActions,
    dialogs: NetworkMusicDialogActions
) {
    androidx.compose.foundation.layout.Column {
        SectionTitle(stringResource(R.string.settings_network))
        Text(
            text = stringResource(R.string.settings_network_test_desc),
            color = NasMusicColors.TextSecondary,
            fontSize = FontSize.button(),
            modifier = Modifier.padding(bottom = FlatSpace.s4, start = FlatSpace.s1)
        )
        // 卡① 连通性：网络测试
        SettingsGroupCard(title = stringResource(R.string.settings_group_connectivity)) {
            NetworkTestCard(state = state, onRun = actions.onRunNetworkTest)
        }

        // 卡② 音乐搜索端点：Meting 预设 + 自定义、Jamendo Client ID（方案 §3.2 同卡）
        // §4.5：把「自定义端点有风险」这句警示合并进卡片 description，不再另起一行灰字
        SettingsGroupCard(
            title = stringResource(R.string.settings_group_search_endpoints),
            description = stringResource(R.string.settings_group_endpoint_risk_desc),
        ) {
            // --- 网络搜索：Meting-API 端点配置 ---
            if (actions.onChangeMetingApiBaseUrl != null) {
                Text(
                    text = stringResource(R.string.settings_meting_api_url_desc),
                    color = NasMusicColors.TextSecondary,
                    fontSize = FontSize.body(),
                    modifier = Modifier.padding(bottom = FlatSpace.s2, start = FlatSpace.s1)
                )
                // 方案 §4B 三轮订正：折叠区 —— 默认只显示当前选中端点 + 展开按钮；
                // 展开后显示全部 5 个预设 + 健康徽标。⛔ 不用纵向滚动（遥控器交互不友好）。
                var endpointsExpanded by remember { mutableStateOf(false) }
                SettingsTile(
                    onClick = { endpointsExpanded = !endpointsExpanded },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    androidx.compose.foundation.layout.Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = SettingsTokens.rowHPadding, vertical = SettingsTokens.rowVPadding),
                        verticalAlignment = androidx.compose.ui.Alignment.CenterVertically
                    ) {
                        Text(
                            text = stringResource(R.string.settings_meting_preset_endpoints),
                            color = com.nasmusic.tv.ui.components.LocalFocusableContentColor.current,
                            fontSize = FontSize.button()
                        )
                        Spacer(modifier = Modifier.weight(1f))
                        Text(
                            text = stringResource(
                                if (endpointsExpanded) R.string.settings_meting_collapse
                                else R.string.settings_meting_expand
                            ),
                            color = NasMusicColors.Primary,
                            fontSize = FontSize.button()
                        )
                    }
                }
                val currentNormalized = state.metingApiBaseUrl.trim().trimEnd('/')
                val allPresets = com.nasmusic.tv.backend.network.MetingApiService.PRESET_ENDPOINTS
                val currentPreset = allPresets.firstOrNull { it.second.trimEnd('/') == currentNormalized }
                // 运行时健康快照（内存态，设置页进入时读一次即可，非门禁项）
                val appContext = LocalContext.current.applicationContext
                val metingService = runCatching {
                    (appContext as? com.nasmusic.tv.NasMusicApp)?.metingApiService
                }.getOrNull()
                val visiblePresets = if (endpointsExpanded) allPresets else listOfNotNull(currentPreset)
                visiblePresets.forEach { (nameRes, url) ->
                    val selected = currentNormalized == url.trimEnd('/')
                    // M2（2026-12-20 审查）：徽标同时反映通用桶与封面链桶 —— 封面链已把端点
                    // 冷却时通用桶仍可能是 HEALTHY，旧实现会让用户在设置页看到「正常」却一直搜不到封面。
                    val generic = metingService?.endpointStatus(url)
                    val cover = if (metingService == null) null else {
                        metingService.endpointStatus(url, coverPurpose = true)
                    }
                    val health = when {
                        generic == null -> null to false
                        generic == com.nasmusic.tv.backend.network.MetingEndpointHealth.Status.COOLDOWN ||
                            cover == com.nasmusic.tv.backend.network.MetingEndpointHealth.Status.COOLDOWN ->
                            stringResource(R.string.meting_health_cooldown) to true
                        generic == com.nasmusic.tv.backend.network.MetingEndpointHealth.Status.DEGRADED ||
                            cover == com.nasmusic.tv.backend.network.MetingEndpointHealth.Status.DEGRADED ->
                            stringResource(R.string.meting_health_degraded) to true
                        else -> stringResource(R.string.meting_health_normal) to false
                    }
                    PresetEndpointRow(
                        name = stringResource(nameRes),
                        url = url,
                        selected = selected,
                        onClick = { actions.onChangeMetingApiBaseUrl(url) },
                        healthLabel = health.first,
                        healthWarning = health.second,
                    )
                }
                // 自定义端点选项
                val isPreset = com.nasmusic.tv.backend.network.MetingApiService.PRESET_ENDPOINTS
                    .any { it.second.trimEnd('/') == currentNormalized }
                val customSelected = !isPreset
                PresetEndpointRow(
                    name = stringResource(R.string.settings_meting_custom_endpoint),
                    url = if (customSelected) state.metingApiBaseUrl else stringResource(R.string.settings_meting_custom_endpoint_desc),
                    selected = customSelected,
                    trailingLabel = stringResource(R.string.settings_meting_api_url_edit),
                    onClick = { dialogs.onShowMetingUrlDialog() }
                )
            }

            // --- 网络搜索：Jamendo Client ID（CC 独立音乐）---
            // ⛔ v2.39.8：已迁至「音乐来源」卡⑤（Jamendo 独立卡，用户 2026-10-28 要求）。
            //    同一份凭据**只能有一个入口** —— 在两个分区各放一份，改一个、看另一个，
            //    正是这次要清掉的重复。
        }

        // 卡③ MV 端点：预设 + 自定义
        if (actions.onChangeMvApiBaseUrl != null) {
            SettingsGroupCard(title = stringResource(R.string.settings_group_mv_endpoints)) {
                Text(
                    text = stringResource(R.string.settings_mv_api_url_desc),
                    color = NasMusicColors.TextSecondary,
                    fontSize = FontSize.body(),
                    modifier = Modifier.padding(bottom = FlatSpace.s2, start = FlatSpace.s1)
                )
                Text(
                    text = stringResource(R.string.settings_mv_preset_endpoints),
                    color = NasMusicColors.TextPrimary,
                    fontSize = FontSize.button(),
                    modifier = Modifier.padding(start = FlatSpace.s1, top = FlatSpace.s2, bottom = FlatSpace.s2)
                )
                val mvCurrentNormalized = state.mvApiBaseUrl.trim().trimEnd('/')
                com.nasmusic.tv.backend.network.mv.BilibiliMvService.ENDPOINT_OPTIONS.forEach { (nameRes, url) ->
                    val selected = mvCurrentNormalized == url.trimEnd('/')
                    PresetEndpointRow(
                        name = stringResource(nameRes),
                        url = url,
                        selected = selected,
                        onClick = { actions.onChangeMvApiBaseUrl(url) }
                    )
                }
                // 自定义端点选项
                val mvIsPreset = com.nasmusic.tv.backend.network.mv.BilibiliMvService.ENDPOINT_OPTIONS
                    .any { it.second.trimEnd('/') == mvCurrentNormalized }
                val mvCustomSelected = !mvIsPreset
                PresetEndpointRow(
                    name = stringResource(R.string.settings_mv_custom_endpoint),
                    url = if (mvCustomSelected) state.mvApiBaseUrl else stringResource(R.string.settings_mv_custom_endpoint_desc),
                    selected = mvCustomSelected,
                    trailingLabel = stringResource(R.string.settings_mv_api_url_edit),
                    onClick = { dialogs.onShowMvUrlDialog() }
                )
            }
        }

        // 卡④ 歌词端点：酷狗、网易云
        if (actions.onChangeLyricsKugouBaseUrl != null || actions.onChangeLyricsNeteaseBaseUrl != null) {
            SettingsGroupCard(title = stringResource(R.string.settings_group_lyrics_endpoints)) {
                // 酷狗端点
                Text(
                    text = stringResource(R.string.settings_lyrics_kugou_url),
                    color = NasMusicColors.TextPrimary,
                    fontSize = FontSize.button(),
                    modifier = Modifier.padding(start = FlatSpace.s1, top = FlatSpace.s1, bottom = FlatSpace.s1)
                )
                SettingsTile(
                    onClick = { dialogs.onShowLyricsKugouDialog() },
                    // ⚠️ 不再自带 `.padding(vertical = FlatSpace.s1)`：SettingsTile 已经给了行外边距，
                    // 再叠一层会变成 8dp（三处端点/Key 行同一处理）。
                    modifier = androidx.compose.ui.Modifier.fillMaxWidth(),
                ) {
                    androidx.compose.foundation.layout.Row(
                        modifier = androidx.compose.ui.Modifier
                            .fillMaxWidth()
                            .padding(horizontal = SettingsTokens.rowHPadding, vertical = SettingsTokens.rowVPadding),
                        verticalAlignment = androidx.compose.ui.Alignment.CenterVertically
                    ) {
                        androidx.compose.foundation.layout.Column(modifier = androidx.compose.ui.Modifier.weight(1f)) {
                            Text(
                                text = state.lyricsKugouBaseUrl.ifBlank { stringResource(R.string.settings_lyrics_url_reset) },
                                color = com.nasmusic.tv.ui.components.LocalFocusableContentColor.current,
                                fontSize = FontSize.body()
                            )
                        }
                        Text(
                            text = stringResource(R.string.settings_lyrics_url_edit),
                            color = NasMusicColors.Primary,
                            fontSize = FontSize.button()
                        )
                    }
                }
                // 网易云端点
                androidx.compose.foundation.layout.Spacer(modifier = androidx.compose.ui.Modifier.height(12.dp))
                Text(
                    text = stringResource(R.string.settings_lyrics_netease_url),
                    color = NasMusicColors.TextPrimary,
                    fontSize = FontSize.button(),
                    modifier = Modifier.padding(start = FlatSpace.s1, top = FlatSpace.s1, bottom = FlatSpace.s1)
                )
                SettingsTile(
                    onClick = { dialogs.onShowLyricsNeteaseDialog() },
                    // ⚠️ 不再自带 `.padding(vertical = FlatSpace.s1)`：SettingsTile 已经给了行外边距，
                    // 再叠一层会变成 8dp（三处端点/Key 行同一处理）。
                    modifier = androidx.compose.ui.Modifier.fillMaxWidth(),
                ) {
                    androidx.compose.foundation.layout.Row(
                        modifier = androidx.compose.ui.Modifier
                            .fillMaxWidth()
                            .padding(horizontal = SettingsTokens.rowHPadding, vertical = SettingsTokens.rowVPadding),
                        verticalAlignment = androidx.compose.ui.Alignment.CenterVertically
                    ) {
                        androidx.compose.foundation.layout.Column(modifier = androidx.compose.ui.Modifier.weight(1f)) {
                            Text(
                                text = state.lyricsNeteaseBaseUrl.ifBlank { stringResource(R.string.settings_lyrics_url_reset) },
                                color = com.nasmusic.tv.ui.components.LocalFocusableContentColor.current,
                                fontSize = FontSize.body()
                            )
                        }
                        Text(
                            text = stringResource(R.string.settings_lyrics_url_edit),
                            color = NasMusicColors.Primary,
                            fontSize = FontSize.button()
                        )
                    }
                }
            }
        }

        // 卡⑤ 天气 API Key
        if (actions.onChangeWeatherApiKey != null) {
            SettingsGroupCard(title = stringResource(R.string.settings_group_weather_key)) {
                Text(
                    text = stringResource(R.string.settings_weather_api_key_desc),
                    color = NasMusicColors.TextSecondary,
                    fontSize = FontSize.body(),
                    modifier = Modifier.padding(bottom = FlatSpace.s2, start = FlatSpace.s1)
                )
                SettingsTile(
                    onClick = { dialogs.onShowWeatherApiKeyDialog() },
                    // ⚠️ 不再自带 `.padding(vertical = FlatSpace.s1)`：SettingsTile 已经给了行外边距，
                    // 再叠一层会变成 8dp（三处端点/Key 行同一处理）。
                    modifier = androidx.compose.ui.Modifier.fillMaxWidth(),
                ) {
                    androidx.compose.foundation.layout.Row(
                        modifier = androidx.compose.ui.Modifier
                            .fillMaxWidth()
                            .padding(horizontal = SettingsTokens.rowHPadding, vertical = SettingsTokens.rowVPadding),
                        verticalAlignment = androidx.compose.ui.Alignment.CenterVertically
                    ) {
                        androidx.compose.foundation.layout.Column(modifier = androidx.compose.ui.Modifier.weight(1f)) {
                            Text(
                                text = if (state.weatherApiKey.isNotBlank()) "···${state.weatherApiKey.takeLast(6)}"
                                       else stringResource(R.string.common_not_set),
                                color = if (state.weatherApiKey.isNotBlank()) NasMusicColors.TextPrimary
                                        else NasMusicColors.TextSecondary,
                                fontSize = FontSize.button()
                            )
                        }
                        Text(
                            text = stringResource(R.string.settings_weather_api_key_edit),
                            color = NasMusicColors.Primary,
                            fontSize = FontSize.button()
                        )
                    }
                }
                // 腾讯位置服务 key（§10.409）：可选，留空则 IP 定位直接走免 key 的 ip.sb。
                Text(
                    text = stringResource(R.string.settings_tencent_map_key_desc),
                    color = NasMusicColors.TextSecondary,
                    fontSize = FontSize.body(),
                    modifier = Modifier.padding(top = FlatSpace.s3, bottom = FlatSpace.s2, start = FlatSpace.s1)
                )
                SettingsTile(
                    onClick = { dialogs.onShowTencentMapKeyDialog() },
                    modifier = androidx.compose.ui.Modifier.fillMaxWidth(),
                ) {
                    androidx.compose.foundation.layout.Row(
                        modifier = androidx.compose.ui.Modifier
                            .fillMaxWidth()
                            .padding(horizontal = SettingsTokens.rowHPadding, vertical = SettingsTokens.rowVPadding),
                        verticalAlignment = androidx.compose.ui.Alignment.CenterVertically
                    ) {
                        androidx.compose.foundation.layout.Column(modifier = androidx.compose.ui.Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.settings_tencent_map_key),
                                color = NasMusicColors.TextSecondary,
                                fontSize = FontSize.small()
                            )
                            Text(
                                text = if (state.tencentMapKey.isNotBlank()) "···${state.tencentMapKey.takeLast(6)}"
                                       else stringResource(R.string.common_not_set),
                                color = if (state.tencentMapKey.isNotBlank()) NasMusicColors.TextPrimary
                                        else NasMusicColors.TextSecondary,
                                fontSize = FontSize.button()
                            )
                        }
                        Text(
                            text = stringResource(R.string.settings_weather_api_key_edit),
                            color = NasMusicColors.Primary,
                            fontSize = FontSize.button()
                        )
                    }
                }
            }
        }
    }
}

/**
 * 【HTTP API】后端列表（方案 §9.3 阶段三）：折叠区 + 健康徽标，行 = 后端名 + 徽标，
 * 点击选默认后端。⛔ 不用纵向滚动（遥控器交互不友好）—— 复用 Meting 端点
 * 折叠区（`PresetEndpointRow`）的既有模式。
 *
 * ⚠️ 只在通道开关打开时渲染（调用方判据）；服务未注册（理论上不会发生）时整块跳过。
 */
@OptIn(androidx.tv.material3.ExperimentalTvMaterial3Api::class)
@Composable
internal fun HttpApiBackendListBlock() {
    val appContext = LocalContext.current.applicationContext
    val metingApp = appContext as? com.nasmusic.tv.NasMusicApp
    val service = metingApp?.httpApiService
    if (service == null) return
    val scope = rememberCoroutineScope()
    val prefs = metingApp?.appPreferences
    var expanded by remember { mutableStateOf(false) }
    var selectedName by remember { mutableStateOf(service.defaultBackendName()) }

    SettingsTile(
        onClick = { expanded = !expanded },
        modifier = Modifier.fillMaxWidth(),
    ) {
        androidx.compose.foundation.layout.Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = SettingsTokens.rowHPadding, vertical = SettingsTokens.rowVPadding),
            verticalAlignment = androidx.compose.ui.Alignment.CenterVertically
        ) {
            Text(
                text = stringResource(R.string.settings_http_api_backends),
                color = com.nasmusic.tv.ui.components.LocalFocusableContentColor.current,
                fontSize = FontSize.button()
            )
            Spacer(modifier = Modifier.weight(1f))
            Text(
                text = stringResource(
                    if (expanded) R.string.settings_meting_collapse
                    else R.string.settings_meting_expand
                ),
                color = NasMusicColors.Primary,
                fontSize = FontSize.button()
            )
        }
    }

    if (expanded) {
        service.backendCatalog().forEach { backend ->
            val health = service.healthStatus(backend.name)
            val (healthLabel, healthWarning) = when (health) {
                com.nasmusic.tv.backend.network.httpapi.HttpApiBackend.Status.HEALTHY ->
                    stringResource(R.string.meting_health_normal) to false
                com.nasmusic.tv.backend.network.httpapi.HttpApiBackend.Status.DEGRADED ->
                    stringResource(R.string.meting_health_degraded) to true
                com.nasmusic.tv.backend.network.httpapi.HttpApiBackend.Status.COOLDOWN ->
                    stringResource(R.string.meting_health_cooldown) to true
                null -> null to false
            }
            PresetEndpointRow(
                name = backendDisplayName(backend.name),
                url = backend.name,
                selected = backend.name == selectedName,
                onClick = {
                    val name = backend.name
                    selectedName = name
                    prefs?.let { p -> scope.launch { p.setHttpApiDefaultBackend(name) } }
                },
                healthLabel = healthLabel,
                healthWarning = healthWarning,
            )
        }
    }
}

/** 后端显示名（GD / 煎饼搜 / 小白 / TuneHub；字符串资源双语）。 */
@Composable
private fun backendDisplayName(name: String): String = when (name) {
    "gd" -> stringResource(R.string.settings_http_api_backend_gd)
    "jbsou" -> stringResource(R.string.settings_http_api_backend_jbsou)
    "xiaobai" -> stringResource(R.string.settings_http_api_backend_xiaobai)
    "tunehub" -> stringResource(R.string.settings_http_api_backend_tunehub)
    "satania" -> stringResource(R.string.settings_http_api_backend_satania)
    else -> name
}

/** 网络测试卡片（原 NETWORK 分支的网络测试瓦片，逻辑搬迁；T11 起走 SettingsTile） */
@OptIn(androidx.tv.material3.ExperimentalTvMaterial3Api::class)
@Composable
private fun NetworkTestCard(state: NetworkMusicSettingsState, onRun: () -> Unit) {
    SettingsTile(
        onClick = onRun,
        modifier = androidx.compose.ui.Modifier.fillMaxWidth(),
        // ⚠️ 原来这里的 `containerColor = SurfaceVariant` + 1dp `Border` 描边一起表达
        // 「这是一张卡、不是普通行」。收口到 SettingsTile 后容器色回到 Surface；
        // 描边本来也画不出来（`FocusableSurface` 的 `background` 排在入参 modifier 之后，
        // 会把描边整条盖住）⇒ 一并去掉，视觉等价。
    ) {
        androidx.compose.foundation.layout.Row(
            modifier = androidx.compose.ui.Modifier
                .fillMaxWidth()
                .padding(horizontal = SettingsTokens.rowHPadding, vertical = SettingsTokens.rowVPadding),
            verticalAlignment = androidx.compose.ui.Alignment.CenterVertically
        ) {
            androidx.tv.material3.Icon(
                imageVector = androidx.compose.material.icons.Icons.Default.Settings,
                contentDescription = null,
                tint = if (state.isNetworkTesting) NasMusicColors.TextSecondary else NasMusicColors.Primary,
                modifier = androidx.compose.ui.Modifier.size(20.dp)
            )
            androidx.compose.foundation.layout.Spacer(modifier = androidx.compose.ui.Modifier.width(12.dp))
            Text(
                text = if (state.isNetworkTesting) stringResource(R.string.settings_network_testing) else stringResource(R.string.settings_network_test),
                color = com.nasmusic.tv.ui.components.LocalFocusableContentColor.current,
                fontSize = FontSize.button()
            )
            androidx.compose.foundation.layout.Spacer(modifier = androidx.compose.ui.Modifier.weight(1f))
            if (state.networkTestStatus.isNotBlank()) {
                val isNetSuccess = state.networkTestStatus.startsWith("success:")
                val netMessage = if (isNetSuccess) state.networkTestStatus.removePrefix("success:") else state.networkTestStatus.removePrefix("error:")
                Row(verticalAlignment = Alignment.CenterVertically) {
                    androidx.tv.material3.Icon(
                        imageVector = if (isNetSuccess) Icons.Filled.Check else Icons.Filled.Close,
                        contentDescription = null,
                        tint = if (isNetSuccess) NasMusicColors.Primary else NasMusicColors.Warning,
                        modifier = Modifier.size(FlatIconSize.small)
                    )
                    Spacer(modifier = Modifier.width(FlatSpace.s1))
                    Text(
                        text = netMessage,
                        color = if (isNetSuccess) NasMusicColors.Primary else NasMusicColors.Warning,
                        fontSize = FontSize.body()
                    )
                }
            }
        }
    }
}

/** 预设端点单选行（Meting/MV 端点列表共用，逻辑搬迁） */
@OptIn(androidx.tv.material3.ExperimentalTvMaterial3Api::class)
@Composable
private fun PresetEndpointRow(
    name: String,
    url: String,
    selected: Boolean,
    onClick: () -> Unit,
    trailingLabel: String? = null,
    healthLabel: String? = null,
    healthWarning: Boolean = false,
) {
    SettingsTile(
        onClick = onClick,
        modifier = androidx.compose.ui.Modifier.fillMaxWidth(),
        // 「已选中」= 唯一的 0.18 底 + Primary 字（§4.7-③ S3），不再手调 containerColor。
        selected = selected,
    ) {
        androidx.compose.foundation.layout.Row(
            modifier = androidx.compose.ui.Modifier
                .fillMaxWidth()
                .padding(horizontal = SettingsTokens.rowHPadding, vertical = SettingsTokens.rowVPadding),
            verticalAlignment = androidx.compose.ui.Alignment.CenterVertically
        ) {
            androidx.compose.foundation.layout.Column(modifier = androidx.compose.ui.Modifier.weight(1f)) {
                Text(
                    text = name,
                    // 选中时 SettingsTile 的 contentColor 已经是 Primary，跟随即可。
                    color = com.nasmusic.tv.ui.components.LocalFocusableContentColor.current,
                    fontSize = FontSize.button()
                )
                Text(
                    text = url,
                    color = com.nasmusic.tv.ui.components.LocalFocusableContentColor.current,
                    fontSize = FontSize.body(),
                    modifier = androidx.compose.ui.Modifier.padding(top = FlatSpace.s1)
                )
            }
            if (healthLabel != null) {
                Text(
                    text = healthLabel,
                    color = if (healthWarning) NasMusicColors.Warning else NasMusicColors.Success,
                    fontSize = FontSize.small(),
                    modifier = androidx.compose.ui.Modifier.padding(start = FlatSpace.s2)
                )
            }
            if (selected && trailingLabel == null) {
                androidx.tv.material3.Icon(
                    imageVector = Icons.Filled.Check,
                    contentDescription = stringResource(R.string.cd_action_selected),
                    tint = NasMusicColors.Primary,
                    modifier = Modifier.size(FlatIconSize.medium)
                )
            }
            if (trailingLabel != null) {
                Text(
                    text = trailingLabel,
                    color = NasMusicColors.Primary,
                    fontSize = FontSize.button()
                )
            }
        }
    }
}
