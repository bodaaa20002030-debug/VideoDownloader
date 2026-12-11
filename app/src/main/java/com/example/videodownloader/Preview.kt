package com.example.videodownloader

import org.json.JSONObject
import java.io.File

object Preview {

    class Source(val url: String, val headers: Map<String, String>)

    private class Cand(val obj: JSONObject, val h: Int, val mp4: Boolean, val direct: Boolean)

    private fun JSONObject.str(key: String): String =
        if (isNull(key)) "" else optString(key, "")

    private fun has(c: String): Boolean = c.isNotEmpty() && c != "none" && c != "null"

    private fun headersOf(o: JSONObject?): Map<String, String> {
        val out = HashMap<String, String>()
        if (o == null) return out
        val keys = o.keys()
        while (keys.hasNext()) {
            val k = keys.next()
            val v = o.optString(k, "")
            if (v.isNotEmpty()) out[k] = v
        }
        return out
    }

    // بنختار صيغة فيها صورة وصوت مع بعض، وجودتها 360p أو أقل لتوفير الباقة
    fun pick(infoPath: String): Source? {
        return try {
            val json = JSONObject(File(infoPath).readText())
            val formats = json.optJSONArray("formats")
            val cands = ArrayList<Cand>()
            if (formats != null) {
                for (i in 0 until formats.length()) {
                    val f = formats.optJSONObject(i) ?: continue
                    val url = f.str("url")
                    if (!url.startsWith("http")) continue
                    if (!has(f.str("vcodec")) || !has(f.str("acodec"))) continue
                    val proto = f.str("protocol")
                    if (proto.contains("dash") || proto.contains("ism")) continue
                    val direct = proto.startsWith("http") && !proto.contains("m3u8")
                    cands.add(Cand(f, f.optInt("height", 0), f.str("ext") == "mp4", direct))
                }
            }

            val under = cands.filter { it.h in 1..360 }
            val chosen: Cand? = if (under.isNotEmpty()) {
                under.sortedWith(
                    compareByDescending<Cand> { it.h }
                        .thenByDescending { it.direct }
                        .thenByDescending { it.mp4 }
                ).first()
            } else {
                val known = cands.filter { it.h > 0 }
                if (known.isNotEmpty()) {
                    known.sortedWith(
                        compareBy<Cand> { it.h }
                            .thenByDescending { it.direct }
                            .thenByDescending { it.mp4 }
                    ).first()
                } else {
                    cands.firstOrNull()
                }
            }

            if (chosen != null) {
                val headers = HashMap<String, String>()
                headers.putAll(headersOf(json.optJSONObject("http_headers")))
                headers.putAll(headersOf(chosen.obj.optJSONObject("http_headers")))
                Source(chosen.obj.str("url"), headers)
            } else {
                val u = json.str("url")
                if (u.startsWith("http")) {
                    Source(u, headersOf(json.optJSONObject("http_headers")))
                } else {
                    null
                }
            }
        } catch (e: Exception) {
            null
        }
    }
}
