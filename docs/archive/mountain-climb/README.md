# 雨后青城山 · 离线副本（bilibili 小玩具 `mountain_climb`）

原页面：<https://www.bilibili.com/toy/mountain_climb/index.html>
游戏本体：`https://www.bilibilitoy.com/toy/mountain_climb/64537919239168-v101783/`

这是整站镜像，不是"另存为网页"。浏览器自带的保存只能拿到外层壳和部分资源，
这个页面真正的代码在一个跨域 iframe 里（`www.bilibilitoy.com`），所以直接保存会得到空白页。

## 怎么打开

- **直接双击 `index.html`** 即可（`file://` 就能跑）。
  页面本身是按离线场景设计的：`file:` 协议下会自动跳过 B 站 SDK、改用
  `config/process-offline.js` 里的后期参数，不会去请求任何外部地址。
- 需要局域网/手机访问时，可在本目录起一个静态服务：

  ```bash
  python -m http.server 8000 --directory docs/archive/mountain-climb
  # 然后访问 http://127.0.0.1:8000/
  ```

## 目录结构

| 路径 | 内容 |
|---|---|
| `index.html` | 本地入口 |
| `src/` | 游戏逻辑：地形、植被、水流、渲染、音频、UI（83 个模块文件） |
| `vendor/` | three.js、第一人称控制、后期处理、加载动画 |
| `styles/` | 页面与 UI 样式 |
| `assets/` | 步态音源（base64 内嵌）、山路题字数据 |
| `config/` | 后期处理参数、B 站互动配置 |
| `_source/` | 原始页面存档：B 站外层壳页 + 未改动的游戏入口 |

## 本副本的改造

相对线上原版共改了 3 个文件，其余 97 个资源文件与服务端 **SHA-256 逐字节一致**。

**1. 去掉强制跳转**（`index.html`）

```html
<script>if(window.self===window.top){window.location.replace("https://www.bilibili.com/toy/...");}</script>
```

它会在页面不是被 iframe 嵌套时强制跳回 bilibili.com，本地打开必然被弹走。
已替换成一行注释，脚本其余部分（包括埋点、加载、渲染）原样保留。

**2. 天气切换与自动游览解锁**（`src/ui/follow-panel.js`）

原版点「切换天气」要先关注 UP 主、点「自动游览」要先给视频投币，两个校验都走 B 站 SDK。
本地没有 SDK，弹窗只会提示"请在 B 站 Toy 中打开"，于是两个按钮都点不动。
现在 `createTrailAccess()` 的 `check()` 直接放行，不再查询任何账号状态：

```js
check(kind,button,begin){
  // 本地离线副本：天气切换与自动游览不再校验 B 站「关注 / 投币」状态
  try{begin();}catch(error){console.error(error);}
},
```

**3. 巡航中切天气不打断**（`src/player/walker.js`）

原本任何一次鼠标按下都会结束自动游览，想边巡航边换天气就会被踢出巡航。
`stopTour()` 现在放过操作栏内的点击，其余位置仍然一按即接管：

```js
if(event?.target?.closest?.('.trail-walk-actions, #tools, #settings, #trail-follow'))return;
```

`_source/toy-index.original.html` 是未改动的原始入口，便于日后比对。

## 玩法速查

- **切换天气**：右下操作栏「切换天气」，四档 —— 雨后 / 晴天 / 山雾 / 细雨，过渡约 4.5 秒淡入。
- **自动游览**：右下操作栏「自动游览」，沿山路自动走到 260 处终点；
  巡航中拖鼠标、按 WASD、点画面任意处会接管；点操作栏切天气或调画质不会打断。
- 长按不动自动行走、拖动环顾、画质与后期参数等原版功能不变。

## 已知限制

- 音源与贴图全部内嵌或程序化生成，不依赖 CDN，断网也能跑。
- 「关注 / 投币」提示弹窗的代码仍留在文件里（已不可达），本地不会再出现。
- 自动游览走到终点会停下，不会循环，这是原版行为。

## 相关文档

- 作为可视化效果（E60）接入 NASMusicTV 的开发方案：
  `docs/archive/e60-qingcheng-trail-plan.md`
  —— 频谱驱动自动巡航、切歌自动换天气、WebView 宿主接线与验收标准。

## 抓取与校验记录

- 抓取方式：以入口 + 模块清单为种子递归解析 HTML / CSS / JS 引用，同源资源全量下载。
- 体量：入口页 + 99 个资源，共 100 个文件 / 约 2.26 MB（不含 `_source` 存档与本说明）。
- 完整性：抓取时 99 个资源全部 GET 回来与服务端做 SHA-256 比对，**99/99 一致**；
  90 个 JS 文件全部通过 `node --check` 语法检查。改造后重新比对，仅上面 2 个 JS 不同。
- 引用闭合：入口与各模块清单里声明的 97 条脚本/样式引用全部能在本地找到对应文件。
- 改造后复检：90 个 JS 再次全部通过 `node --check`；两个被改文件与线上原版 `diff`，
  确认差异只含上面三段；`check()` 用最小 DOM 桩验证放行 2/2、B 站 SDK 调用 0 次。
