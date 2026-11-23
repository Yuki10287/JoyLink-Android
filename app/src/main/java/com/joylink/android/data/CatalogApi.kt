package com.joylink.android.data

import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URI

class CatalogApi {
    companion object {
        const val BASE_URL = "https://joylink.trueisdui.online"
        fun decodeGame(json: JSONObject, order: Int, time: Long) = Game(
            id = json.getString("id"), name = json.getString("name"),
            description = json.optString("description"), categoryName = json.optString("categoryName", "其他"),
            coverUrl = json.optString("coverUrl"), minPlayers = json.optInt("minPlayers", 1),
            maxPlayers = json.optInt("maxPlayers", 1),
            languages = json.optJSONArray("languages")?.let { a -> (0 until a.length()).joinToString(",") { a.getString(it) } } ?: "",
            dailyRent = json.getString("dailyRent"), deposit = json.getString("deposit"),
            availableStock = json.optInt("availableStock"), catalogOrder = order, savedAt = time
        )
        fun coverAddress(path: String): String? = runCatching {
            URI(BASE_URL).resolve(path).takeIf { it.scheme == "https" && it.host == "joylink.trueisdui.online" }?.toString()
        }.getOrNull()
    }

    // Only public, read-only catalogue requests. No account or transaction endpoints.
    fun fetchAll(time: Long): List<Game> {
        val result = mutableListOf<Game>()
        var page = 1
        do {
            val connection = URI("$BASE_URL/api/games?page=$page&pageSize=50").toURL().openConnection() as HttpURLConnection
            val data = try {
                connection.connectTimeout = 12_000; connection.readTimeout = 15_000
                connection.setRequestProperty("Accept", "application/json")
                connection.setRequestProperty("User-Agent", "JoyLinkAndroid/0.1")
                if (connection.responseCode != 200) throw IOException("目录服务暂不可用（${connection.responseCode}）")
                val envelope = JSONObject(connection.inputStream.bufferedReader().use { it.readText() })
                if (envelope.optString("code") != "SUCCESS") throw IOException("目录响应异常")
                envelope.getJSONObject("data")
            } finally { connection.disconnect() }
            check(data.getInt("page") == page) { "目录页码异常" }
            val list = data.getJSONArray("list")
            for (i in 0 until list.length()) result.add(decodeGame(list.getJSONObject(i), result.size, time))
            val total = data.getInt("total")
            if (result.size >= total) {
                check(result.size == total && result.distinctBy { it.id }.size == total) { "目录分页不完整" }
                return result
            }
            check(list.length() > 0 && page < 100) { "目录分页异常" }
            page++
        } while (true)
    }
}
