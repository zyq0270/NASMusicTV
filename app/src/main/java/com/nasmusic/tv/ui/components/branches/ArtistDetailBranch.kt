package com.nasmusic.tv.ui.components.branches

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.tv.material3.ExperimentalTvMaterial3Api
import com.nasmusic.tv.data.model.Screen
import com.nasmusic.tv.data.model.Song
import com.nasmusic.tv.data.model.ServerConfig
import com.nasmusic.tv.ui.viewmodel.MainViewModel
import com.nasmusic.tv.data.model.*
import com.nasmusic.tv.ui.screens.*
import com.nasmusic.tv.ui.screens.library.*
import com.nasmusic.tv.ui.screens.settings.*
import com.nasmusic.tv.ui.screens.netdisk.*
import com.nasmusic.tv.ui.screens.stats.*
import com.nasmusic.tv.ui.viewmodel.*

/**
 * ArtistDetail 分支提取自 AppRoot（Method too large 根治：分支下沉 branches/）。
 * 分支体逐行搬迁，外层共享状态经参数注入。
 */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
internal fun ArtistDetailBranch(
    viewModel: MainViewModel,
    onPickSongForPlaylist: (Song) -> Unit
) {
                    // M7 修复：下载进度流下沉到分支内收集（原 AppRoot 顶层收集下传）
                    val songDownloadStates by viewModel.songDownloadStates.collectAsState(initial = emptyMap())
                    val selectedArtistName by viewModel.selectedArtistName.collectAsState(initial = null)
                    val artistDetailSongsCache by viewModel.artistDetailSongsCache.collectAsState(initial = emptyMap())
                    val artistSongs = selectedArtistName?.let { artistDetailSongsCache[it] } ?: emptyList()
                    // 用合并后的 _mergedArtists（已应用 resolvedArtistCovers 封面缓存）查找，
                    // 而非原始 _artists：百度/本地艺术家不在 _artists，且 _artists 的 coverUrl 未应用解析缓存，
                    // 导致详情页左侧封面不显示。
                    val artistsState by viewModel.mergedArtists.collectAsState(initial = emptyList())
                    val selectedArtist = selectedArtistName?.let { name ->
                        val key = com.nasmusic.tv.util.ArtistSplitter.normalizeKey(name)
                        artistsState.find {
                            com.nasmusic.tv.util.ArtistSplitter.normalizeKey(it.name) == key
                        }
                    }
                    val favoriteIds by viewModel.favoriteIds.collectAsState(initial = emptySet())
                    // v1.12：艺术家详情的专辑 tab 只列该艺术家的专辑（缺失时从歌曲专辑名兜底）
                    val allAlbums by viewModel.mergedAlbums.collectAsState(initial = emptyList())
                    val artistAlbums = remember(selectedArtistName, allAlbums, artistSongs) {
                        val name = selectedArtistName ?: return@remember emptyList()
                        val key = com.nasmusic.tv.util.ArtistSplitter.normalizeKey(name)
                        val matched = allAlbums.filter {
                            com.nasmusic.tv.util.ArtistSplitter.normalizeKey(it.artist) == key
                        }
                        if (matched.isNotEmpty()) matched
                        else artistSongs.mapNotNull { it.album?.takeIf { a -> a.isNotBlank() } }
                            .distinct()
                            .map { albumName ->
                                // 审查 L9：兜底合成专辑补封面与曲目数（取该专辑歌曲的首个封面），
                                // 避免点进专辑详情时封面/曲目为空
                                val songsOfAlbum = artistSongs.filter { it.album == albumName }
                                com.nasmusic.tv.data.model.Album(
                                    id = "artist_album_$albumName",
                                    name = albumName,
                                    artist = name,
                                    coverUrl = songsOfAlbum.firstNotNullOfOrNull { s ->
                                        s.coverUrl?.takeIf { it.isNotBlank() }
                                    },
                                    songCount = songsOfAlbum.size,
                                )
                            }
                    }
                    // 详情三态：按当前歌手名从 ViewModel 的按名状态中取值。
                    val detailLoading by viewModel.artistDetailLoading.collectAsState(initial = emptySet())
                    val detailErrors by viewModel.artistDetailErrors.collectAsState(initial = emptyMap())
                    val isDetailLoading = selectedArtistName?.let { it in detailLoading } ?: false
                    val detailError = selectedArtistName?.let { detailErrors[it] }
                    if (selectedArtistName != null) {
                        ArtistDetailScreen(
                            artist = selectedArtist,
                            artistName = selectedArtistName!!,
                            songs = artistSongs,
                            viewModel = viewModel,
                            onPlaySong = { song ->
                                viewModel.playQueue(artistSongs, artistSongs.indexOf(song).coerceAtLeast(0))
                                viewModel.navVM.navigateTo(Screen.NowPlaying)
                            },
                            onPlayAll = { songList ->
                                viewModel.playQueue(songList)
                                viewModel.navVM.navigateTo(Screen.NowPlaying)
                            },
                            onBack = { viewModel.navVM.navigateTo(Screen.Library) },
                            queueSongIds = viewModel.queueSongIds.collectAsState(initial = emptySet()).value,
                            onToggleQueue = { song -> viewModel.playerVM.toggleQueueSong(song) },
                            // 批量「加入队列」只增不删；逐首 ☰/✓ 才走 toggleQueueSong。
                            onAddSongsToQueue = { songList -> viewModel.playerVM.addSongsToQueue(songList) },
                            favoriteIds = favoriteIds,
                            onToggleFavorite = { song -> viewModel.toggleNetworkFavorite(song) },
                            onAddToPlaylist = { song -> onPickSongForPlaylist(song) },
                            downloadStates = songDownloadStates,
                            onDownloadSong = { song -> viewModel.downloadVM.downloadSong(song) },
                            onDeleteDownloadSong = { song -> viewModel.downloadVM.deleteDownload(song) },
                            isLoading = isDetailLoading,
                            errorMessage = detailError,
                            onRetry = { selectedArtistName?.let { viewModel.openArtistDetail(it, forceReload = true) } },
                            albums = artistAlbums,
                            onOpenAlbumDetail = { album -> viewModel.openAlbumDetail(album) }
                        )
                    }
}
