"""Folds the LoRA weights into the base model and saves a plain Hugging Face checkpoint plus the SentencePiece tokenizer."""
import argparse, shutil
import torch
from huggingface_hub import hf_hub_download
from peft import AutoPeftModelForCausalLM

BASE = "google/gemma-3-270m-it"


def main():
    ap = argparse.ArgumentParser(); ap.add_argument("--lora", default="out/lora"); ap.add_argument("--out", default="out/merged"); a = ap.parse_args()
    model = AutoPeftModelForCausalLM.from_pretrained(a.lora, torch_dtype=torch.float32).merge_and_unload()
    model.save_pretrained(a.out, safe_serialization=True)
    shutil.copy(hf_hub_download(BASE, "tokenizer.model"), f"{a.out}/tokenizer.model")
    print("merged into", a.out)


if __name__ == "__main__":
    main()
