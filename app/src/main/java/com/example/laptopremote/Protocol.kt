package com.example.laptopremote

import org.json.JSONObject

/** Keep these message names/fields synchronized with the laptop host agent. */
object Protocol {
    fun mouseMove(dx: Float, dy: Float) = JSONObject()
        .put("type", "mouse_move").put("dx", dx.toDouble()).put("dy", dy.toDouble())
    fun mouseAbs(x: Float, y: Float) = JSONObject()
        .put("type", "mouse_abs").put("x", x.coerceIn(0f, 1f).toDouble())
        .put("y", y.coerceIn(0f, 1f).toDouble())
    fun click(button: String, action: String = "click") = JSONObject()
        .put("type", "click").put("button", button).put("action", action)
    fun doubleClick(button: String = "left") = JSONObject()
        .put("type", "double_click").put("button", button)
    fun scroll(dx: Int, dy: Int) = JSONObject()
        .put("type", "scroll").put("dx", dx).put("dy", dy)
    fun key(code: String, action: String) = JSONObject()
        .put("type", "key").put("code", code).put("action", action)
    fun text(value: String) = JSONObject().put("type", "text").put("value", value)
    fun system(command: String) = JSONObject().put("type", "system").put("command", command)
    fun settings(quality: String) = JSONObject().put("type", "settings").put("quality", quality)
    fun disconnect() = JSONObject().put("type", "disconnect")
}
