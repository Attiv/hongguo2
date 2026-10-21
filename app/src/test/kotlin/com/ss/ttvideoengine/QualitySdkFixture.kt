package com.ss.ttvideoengine

enum class Resolution { High, SuperHigh, ExtremelyHigh }

class TTVideoEngine {
    var currentResolution = Resolution.High
    fun configResolution(value: Resolution) { currentResolution = value }
}
