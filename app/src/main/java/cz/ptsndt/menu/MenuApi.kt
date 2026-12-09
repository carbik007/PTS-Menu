package cz.ptsndt.menu

import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.text.Normalizer
import java.util.Calendar
import java.util.Locale

object MenuApi {
    private const val ENDPOINT = "https://denni-menu-ostrava-pts.carbik733747.chatgpt.site/api/menus"

    fun load(dayOffset: Int = 0): MenuData {
        val calendar = Calendar.getInstance().apply { add(Calendar.DAY_OF_YEAR, dayOffset) }
        val requestedDate = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(calendar.time)
        val query = "date=${URLEncoder.encode(requestedDate, "UTF-8")}&dayOffset=$dayOffset&_=${System.currentTimeMillis()}"
        val connection = (URL("$ENDPOINT?$query").openConnection() as HttpURLConnection).apply {
            connectTimeout = 15_000
            readTimeout = 45_000
            requestMethod = "GET"
            setRequestProperty("Accept", "application/json")
            setRequestProperty("Cache-Control", "no-cache")
            useCaches = false
        }
        try {
            if (connection.responseCode !in 200..299) error("Server vrátil chybu ${connection.responseCode}")
            val root = JSONObject(connection.inputStream.bufferedReader().use { it.readText() })
            val restaurantsJson = root.getJSONArray("restaurants")
            val restaurants = buildList {
                for (i in 0 until restaurantsJson.length()) {
                    val r = restaurantsJson.getJSONObject(i)
                    val itemsJson = r.getJSONArray("items")
                    val items = buildList {
                        for (j in 0 until itemsJson.length()) {
                            val item = itemsJson.getJSONObject(j)
                            val name = item.getString("name")
                            add(MenuItem(name, item.optString("price").ifBlank { null }, stableId(name), selectable = !isSoup(name)))
                        }
                    }
                    add(Restaurant(
                        id = r.getString("id"), name = r.getString("name"),
                        address = r.getString("address"), distance = r.getString("distance"),
                        sourceUrl = r.getString("sourceUrl"), items = items,
                        note = r.optString("note").ifBlank { null }
                    ))
                }
            }
            return MenuData(root.getString("date"), root.getString("updatedAt"), restaurants)
        } finally { connection.disconnect() }
    }

    private fun stableId(value: String): String = MessageDigest.getInstance("SHA-256")
        .digest(value.lowercase().trim().toByteArray())
        .take(10).joinToString("") { "%02x".format(it) }

    private fun isSoup(value: String): Boolean {
        val name = Normalizer.normalize(value.lowercase(Locale("cs", "CZ")), Normalizer.Form.NFD)
            .replace(Regex("\\p{M}+"), "")
        return listOf(
            "polev", "vyvar", "cesneck", "bramborack", "kyselic", "kulajd",
            "zelack", "drstk", "gulasov", "frankfurt", "bujon"
        ).any { it in name }
    }
}
