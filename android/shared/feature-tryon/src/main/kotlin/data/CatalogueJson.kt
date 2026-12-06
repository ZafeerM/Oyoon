package oyoon.feature.tryon.data

import oyoon.core.geometry.Point2
import oyoon.core.model.CatalogueFrame
import oyoon.core.model.Sprite
import oyoon.core.model.SpriteAnchors
import oyoon.core.model.ToleranceBand
import org.json.JSONArray
import org.json.JSONObject

/** JSON from the API (`contracts/openapi.yaml`) to `:shared:core` types. */
internal object CatalogueJson {

    fun frames(text: String): List<CatalogueFrame> {
        val array = JSONArray(text)
        return (0 until array.length()).map { frame(array.getJSONObject(it)) }
    }

    fun bands(text: String): List<ToleranceBand> {
        val array = JSONArray(text)
        return (0 until array.length()).map {
            val o = array.getJSONObject(it)
            ToleranceBand(
                check = o.getString("check"),
                goodMinMm = o.getDouble("good_min_mm"),
                goodMaxMm = o.getDouble("good_max_mm"),
                okMinMm = o.getDouble("ok_min_mm"),
                okMaxMm = o.getDouble("ok_max_mm"),
                source = o.getString("source"),
            )
        }
    }

    private fun frame(o: JSONObject) = CatalogueFrame(
        id = o.getString("id"),
        name = o.getString("name"),
        lensWidthMm = o.getInt("lens_width_mm"),
        lensHeightMm = o.getDouble("lens_height_mm"),
        bridgeMm = o.getInt("bridge_mm"),
        templeLengthMm = o.getInt("temple_length_mm"),
        totalWidthMm = o.getDouble("total_width_mm"),
        shape = o.getString("shape"),
        material = o.getString("material"),
        colour = o.getString("colour"),
        priceRs = o.getInt("price_rs"),
        sprite = sprite(o),
        // Older servers do not send model_url at all.
        modelUrl = if (o.isNull("model_url")) null else o.getString("model_url").ifBlank { null },
    )

    /** The frame's sprite, or null when it has none or its anchors are broken (then it is not drawn). */
    private fun sprite(o: JSONObject): Sprite? {
        if (o.isNull("sprite_url") || o.isNull("anchors")) return null
        val a = o.getJSONObject("anchors")
        fun point(name: String): Point2 = a.getJSONArray(name).let { Point2(it.getDouble(0), it.getDouble(1)) }
        return try {
            Sprite(
                url = o.getString("sprite_url"),
                anchors = SpriteAnchors(
                    bridge = point("bridge"),
                    lensLeft = point("lens_left"),
                    lensRight = point("lens_right"),
                    hingeLeft = point("hinge_left"),
                    hingeRight = point("hinge_right"),
                ),
            )
        } catch (e: Exception) {
            null
        }
    }
}
