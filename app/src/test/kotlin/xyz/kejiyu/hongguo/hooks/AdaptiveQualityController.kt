package xyz.kejiyu.hongguo.hooks

import com.ss.ttvideoengine.Resolution
import com.ss.ttvideoengine.TTVideoEngine
import com.ss.ttvideoengine.model.VideoModel

class AdaptiveQualityController {
    @JvmField val engineNew = TTVideoEngine()
    @JvmField var currentNew = Resolution.High
    @JvmField var manualNew = false
    @JvmField var switching = false
    fun selectNew(value: Resolution) {
        currentNew = value
        engineNew.configResolution(value)
        manualNew = true
    }
    fun onVideoStreamBitrateChanged(value: Resolution, bitrate: Int) { manualNew = false }
    fun loadNew(model: VideoModel) {}
    fun loadNew(model: VideoModel, unrelated: String) {}
    fun prepareNew(model: VideoModel, position: Long, id: String) {}
}
