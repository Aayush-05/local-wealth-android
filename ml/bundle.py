"""TFLite model + tokenizer -> the .task file MediaPipe LlmInference loads, with Gemma's chat template built in
(the same wrapping the training data used). Runs with mediapipe 0.10.21 in its own environment (see the notebook)."""
import argparse
from pathlib import Path
from mediapipe.tasks.python.genai import bundler


def main():
    ap = argparse.ArgumentParser(); ap.add_argument("--tflite", default="out/tflite"); ap.add_argument("--merged", default="out/merged")
    ap.add_argument("--out", default="out/lw-extractor.task"); a = ap.parse_args()
    bundler.create_bundle(bundler.BundleConfig(
        tflite_model=str(next(Path(a.tflite).glob("lw_extractor*.tflite"))), tokenizer_model=f"{a.merged}/tokenizer.model",
        start_token="<bos>", stop_tokens=["<eos>", "<end_of_turn>"], output_filename=a.out,
        prompt_prefix="<start_of_turn>user\n", prompt_suffix="<end_of_turn>\n<start_of_turn>model\n",
    ))
    print("wrote", a.out, f"{Path(a.out).stat().st_size / 2**20:.0f} MB")


if __name__ == "__main__":
    main()
