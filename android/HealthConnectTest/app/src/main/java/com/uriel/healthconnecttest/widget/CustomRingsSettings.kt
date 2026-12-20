package com.uriel.healthconnecttest.widget

import android.content.Context
import com.uriel.healthconnecttest.sync.NutritionMetric
import org.json.JSONArray
import org.json.JSONObject

enum class RingsBackground { Solid, Transparent, Image }
data class RingChoice(val metric: NutritionMetric, val color: Int)
data class CustomRingsSettings(
    val rings: List<RingChoice> = NutritionMetric.entries.mapIndexed { i, metric -> RingChoice(metric, DEFAULT_COLORS[i]) },
    val background: RingsBackground = RingsBackground.Solid,
    val backgroundColor: Int = 0xFF201A2D.toInt(),
    val imageName: String = "",
    val cornerRadius: Float = .25f,
    val centerTextSize: Float = 20f,
    val showUnits: Boolean = true,
    val textColor: Int = 0xFFFFFFFF.toInt(),
    val centerMetric: NutritionMetric = NutritionMetric.Calories
) {
    init {
        require(rings.size in 1..5 && rings.map { it.metric }.distinct().size == rings.size)
        require(cornerRadius.isFinite() && cornerRadius in 0f..1f)
        require(centerTextSize.isFinite() && centerTextSize in 8f..40f)
        require(imageName.isEmpty() || imageName.matches(Regex("rings-[a-f0-9-]+\\.jpg")))
    }
    fun json(): String = JSONObject().put("rings", JSONArray().apply { rings.forEach { put(JSONObject()
        .put("metric", it.metric.name).put("color", it.color)) } })
        .put("background", background.name).put("backgroundColor", backgroundColor).put("imageName", imageName)
        .put("cornerRadius", cornerRadius).put("centerTextSize", centerTextSize).put("showUnits", showUnits)
        .put("textColor", textColor).put("centerMetric", centerMetric.name).toString()
    companion object {
        val DEFAULT_COLORS = listOf(0xFFA66BFF.toInt(), 0xFFFF72C5.toInt(), 0xFF45BDFF.toInt(), 0xFFFFB34D.toInt(), 0xFF6CD78E.toInt())
        fun parse(value: String): CustomRingsSettings {
            val j = JSONObject(value); val array = j.getJSONArray("rings")
            return CustomRingsSettings((0 until array.length()).map { i -> val item = array.getJSONObject(i)
                RingChoice(NutritionMetric.valueOf(item.getString("metric")), item.getInt("color")) },
                RingsBackground.valueOf(j.getString("background")), j.getInt("backgroundColor"), j.optString("imageName"),
                j.getDouble("cornerRadius").toFloat(), j.getDouble("centerTextSize").toFloat(), j.getBoolean("showUnits"),
                j.getInt("textColor"), NutritionMetric.valueOf(j.getString("centerMetric")))
        }
    }
}

object CustomRingsStore {
    fun imageFile(context: Context, name: String) = java.io.File(java.io.File(context.filesDir, "ring_backgrounds"), name)
    private fun prefs(context: Context) = context.getSharedPreferences("custom_rings_widgets", Context.MODE_PRIVATE)
    fun read(context: Context, id: Int) = runCatching { CustomRingsSettings.parse(prefs(context).getString("widget_$id", "")!!) }.getOrDefault(CustomRingsSettings())
    fun save(context: Context, id: Int, settings: CustomRingsSettings) { prefs(context).edit().putString("widget_$id", settings.json()).apply() }
    fun delete(context: Context, id: Int) {
        val settings = read(context, id)
        if (settings.imageName.isNotBlank()) imageFile(context, settings.imageName).delete()
        prefs(context).edit().remove("widget_$id").apply()
    }
}
