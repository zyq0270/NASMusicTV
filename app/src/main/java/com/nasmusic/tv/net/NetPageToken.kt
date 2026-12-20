package com.nasmusic.tv.net

/**
 * 扫码页共用的「token 回传」JS 片段（D1，2026-12-20 全量复审）。
 *
 * ## 为什么需要
 *
 * 鉴权（[LocalServerAuth]）只认 query `t=` 或 Cookie `auth=`。两条 Cookie 路径都不可靠：
 * - 部分手机浏览器（含小米自带）不给「IP 站点」存 Cookie ⇒ 扫码打开页面后提交必 403；
 * - Cookie 名统一 `auth` 且按 domain 不区分端口 ⇒ 先后扫两个服务时后者 token 覆盖前者。
 *
 * 二维码 URL 里本来就带一次性 token，所以页面用 [apiUrl] 把它显式带回**每个**请求，
 * 彻底不依赖 Cookie。⛔ 新增扫码页或新增请求时，URL 一律包一层 `apiUrl(...)`。
 */
internal object NetPageToken {

    /** 注入到各扫码页 `<script>` 开头的 helper（与 BackupTransferServer 的原实现逐字一致） */
    const val JS: String = """
function apiUrl(p){
  var m=location.search.match(/[?&]t=([^&]+)/);
  if(!m)return p;
  return p+(p.indexOf('?')>=0?'&':'?')+'t='+encodeURIComponent(m[1]);
}
"""
}
