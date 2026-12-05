package app.scannerx.update

import org.json.JSONObject

/** GitHub 上的一个发布版本。[apkUrl] 为空表示这个版本没有附带安装包。 */
data class Release(
    val version: String,
    val notes: String,
    val apkUrl: String?,
    val apkName: String?,
    val apkSize: Long,
) {
    companion object {
        /** 解析 `GET /repos/{owner}/{repo}/releases/latest` 的响应；格式不对时抛出异常。 */
        fun parse(json: String): Release {
            val root = JSONObject(json)
            val assets = root.optJSONArray("assets")
            var apk: JSONObject? = null
            if (assets != null) {
                for (index in 0 until assets.length()) {
                    val asset = assets.getJSONObject(index)
                    if (asset.optString("name").endsWith(".apk", ignoreCase = true)) {
                        apk = asset
                        break
                    }
                }
            }
            return Release(
                version = Versions.normalize(root.getString("tag_name")),
                notes = (if (root.isNull("body")) "" else root.optString("body")).trim(),
                apkUrl = apk?.optString("browser_download_url")?.takeIf { it.startsWith("https://") },
                apkName = apk?.optString("name"),
                apkSize = apk?.optLong("size") ?: 0L,
            )
        }
    }
}

object Versions {
    /** 去掉标签前缀：`v0.1.0` → `0.1.0`。 */
    fun normalize(tag: String): String = tag.trim().removePrefix("v").removePrefix("V")

    /**
     * 逐段按数值比较版本号：`0.10.0` 大于 `0.9.1`，缺少的段视为 0（`1.0` 等于 `1.0.0`）。
     * 每段只取开头的数字，`1.2.0-beta` 的第三段按 0 处理。
     */
    fun compare(a: String, b: String): Int {
        val left = parts(a)
        val right = parts(b)
        for (index in 0 until maxOf(left.size, right.size)) {
            val difference = left.getOrElse(index) { 0L }.compareTo(right.getOrElse(index) { 0L })
            if (difference != 0) return difference
        }
        return 0
    }

    fun isNewer(candidate: String, current: String): Boolean = compare(candidate, current) > 0

    private fun parts(version: String): List<Long> =
        normalize(version).split('.').map { part -> part.takeWhile(Char::isDigit).take(18).toLongOrNull() ?: 0L }
}
