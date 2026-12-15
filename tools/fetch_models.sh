#!/usr/bin/env bash
# Downloads Google's ready-made on-device models into LW's AI packs, for building a release (or testing one).
#   ai_embedder:  EmbeddingGemma 300M (smart categories)        ~175 MB
#   ai_assistant: Gemma 3 1B int4 (Ask LW on 6 GB+ phones)       ~530 MB
# LW's own message model (ai_extractor) comes from ml/LW_train_extractor.ipynb instead.
#
# Both repos are gated: sign in at huggingface.co and accept the Gemma terms on
#   https://huggingface.co/litert-community/embeddinggemma-300m
#   https://huggingface.co/litert-community/Gemma3-1B-IT
# then run this. It asks for a Hugging Face Read token (input hidden), or uses $HF_TOKEN if set.
set -euo pipefail
cd "$(dirname "$0")/.."

token="${HF_TOKEN:-}"
if [[ -z "$token" && -f "$HOME/.cache/huggingface/token" ]]; then token="$(cat "$HOME/.cache/huggingface/token")"; fi
if [[ -z "$token" ]]; then read -r -s -p "Hugging Face Read token: " token; echo; fi

fetch() { # repo file destination
  local dest="$3"
  if [[ -s "$dest" ]]; then echo "have $(basename "$dest")"; return; fi
  echo "downloading $2"
  mkdir -p "$(dirname "$dest")"
  if ! curl -fL --progress-bar -H "Authorization: Bearer $token" -o "$dest.part" "https://huggingface.co/$1/resolve/main/$2"; then
    rm -f "$dest.part"
    echo "Couldn't download $2. Did you accept the terms on https://huggingface.co/$1 with the account that owns this token?" >&2
    exit 1
  fi
  mv "$dest.part" "$dest"
}

fetch litert-community/embeddinggemma-300m embeddinggemma-300M_seq256_mixed-precision.tflite ai_embedder/src/main/assets/embedder/embeddinggemma-300m.tflite
fetch litert-community/embeddinggemma-300m sentencepiece.model ai_embedder/src/main/assets/embedder/sentencepiece.model
fetch litert-community/Gemma3-1B-IT Gemma3-1B-IT_multi-prefill-seq_q4_ekv2048.task "ai_assistant/src/main/assets/assistant#group_large/gemma3-1b-it-int4.task"
rm -f ai_embedder/src/main/assets/embedder/placeholder.txt "ai_assistant/src/main/assets/assistant#group_large/placeholder.txt"
echo "Done. Models are in the AI packs; build with ./gradlew :app:bundleRelease"
