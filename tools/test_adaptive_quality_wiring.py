import pathlib
import unittest

SOURCE = (pathlib.Path(__file__).resolve().parents[1] /
          'app/src/main/kotlin/xyz/kejiyu/hongguo/hooks/Hooks.kt').read_text()


class AdaptiveQualityWiringTest(unittest.TestCase):
    def test_background_discovery_replaces_version_only_initialization(self):
        self.assertTrue('QualityTargetResolver.resolve(' in SOURCE)
        self.assertTrue('hongguo-quality-discovery' in SOURCE)
        install = SOURCE[SOURCE.index('fun installBusinessHooks('):]
        self.assertTrue('gQualityNames = QualityTargetNames.forVersion(' not in install)

    def test_cold_start_buffers_models_and_callbacks_before_installing_native_hooks(self):
        self.assertTrue('QualityPlaybackBuffer()' in SOURCE)
        self.assertTrue('"setVideoEngineCallback"' in SOURCE)
        self.assertTrue('"setVideoModel"' in SOURCE)
        self.assertTrue('buffer.close' in SOURCE)
        self.assertTrue('buffer.complete(ticket, success)' in SOURCE)
        self.assertTrue('pending.selectionCallers' in SOURCE)

    def test_only_video_model_overloads_are_hooked(self):
        self.assertTrue('com.ss.ttvideoengine.model.VideoModel' in SOURCE)
        self.assertTrue('No verified VideoModel hooks installed' in SOURCE)


if __name__ == '__main__':
    unittest.main()
