"""Merged checkpoint -> int8 multi-signature TFLite model, with ai-edge-torch 0.6.0 (the release whose Gemma 3 270M
export the app's MediaPipe runtime, tasks-genai 0.10.27, loads). Runs on CPU in its own environment (see the notebook)."""
import argparse
from pathlib import Path
from ai_edge_torch.generative.examples.gemma3 import gemma3
from ai_edge_torch.generative.utilities import converter

# Must cover the app's longest prompt plus the answer: OnDeviceLlm uses maxTokens 1280.
PREFILL, KV_CACHE = 512, 1280


def main():
    ap = argparse.ArgumentParser(); ap.add_argument("--merged", default="out/merged"); ap.add_argument("--out", default="out/tflite"); a = ap.parse_args()
    model = gemma3.build_model_270m(a.merged)
    assert model is not None, "checkpoint tensor names didn't match the Gemma 3 270M layout"
    Path(a.out).mkdir(parents=True, exist_ok=True)
    converter.convert_to_tflite(model, output_path=a.out, output_name_prefix="lw_extractor",
                                prefill_seq_len=PREFILL, kv_cache_max_len=KV_CACHE, quantize="dynamic_int8")
    print("wrote", next(Path(a.out).glob("lw_extractor*.tflite")))


if __name__ == "__main__":
    main()
