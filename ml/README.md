# LW on-device model

LW reads bank messages with rules first. A small model handles the rest:

1. **Extraction**: bank messages the rule parser can't read (new banks, new formats). Output is JSON; the app
   throws away any value that doesn't literally appear in the message (`ai/ExtractionPrompt.kt`).
2. **Ask LW**: turns free-form questions into a `QueryPlan` (`engine/assistant/QueryPlan.kt`). The app runs the plan
   itself; the model never does arithmetic.

Phones with Gemini Nano (AICore) can use that instead. Every other phone uses a fine-tuned **Gemma 3 270M**,
int8, delivered by Google Play as the fast-follow AI pack `:ai_extractor` (~300 MB). Two ready-made Google models
sit beside it: EmbeddingGemma (`:ai_embedder`, smart categories) and Gemma 3 1B (`:ai_assistant`, Ask LW on 6 GB+
phones). Fetch those with `tools/fetch_models.sh`; only the 270M model is trained here.

## Train it (Google Colab, free GPU)

Open **`LW_train_extractor.ipynb`** in [Colab](https://colab.research.google.com) (File → Upload notebook) and follow
the three setup steps at the top: T4 GPU runtime, accept the Gemma terms, add an `HF_TOKEN` secret. Run all. It
downloads `lw-extractor.task` at the end; copy it to `ai_extractor/src/main/assets/extractor/`.

The notebook is generated from the scripts in this folder: after editing any of them, run
`python3 ml/make_notebook.py` (CI checks it's up to date).

## Pipeline (what the notebook runs)

```
python make_dataset.py --out out/data            # synthetic conversations, train/val/test split
python finetune.py --data out/data --out out/lora # LoRA on google/gemma-3-270m-it (bf16 on A100/L4, fp32 on T4)
python evaluate.py --data out/data --model out/lora  # the acceptance bar below, with the app's own validation
python merge.py --lora out/lora --out out/merged  # plain HF checkpoint + tokenizer.model
python convert.py --merged out/merged --out out/tflite   # ai-edge-torch 0.6.0, its own env (torch 2.8, CPU)
python bundle.py --tflite out/tflite --merged out/merged --out out/lw-extractor.task  # mediapipe 0.10.21, own env
```

Training examples are conversations, so they get Gemma's chat template; `bundle.py` writes the same template into the
`.task`, and MediaPipe applies it on the phone. `prompts.py` must match the Kotlin prompts byte for byte:
`python3 ml/check_prompts.py` verifies it (CI too). If you change a prompt in Kotlin, change it here and retrain.

The converter and bundler are pinned to the versions whose output the app's runtime (MediaPipe tasks-genai 0.10.27)
loads. Google has since moved to `litert-torch` and `.litertlm` files for its LiteRT-LM runtime; moving LW there is a
runtime change in `ai/LlmEngine.kt`, not just a notebook change.

Gemma is used under the Gemma Terms of Use; accept them on Hugging Face before downloading the base model.
No real user messages are used for training. LW never uploads anything, so there is no telemetry to train on.

## Acceptance bar before shipping a model

On the held-out test set, after the app's validation:

| Metric | Bar |
|---|---|
| Amount exact match (financial messages) | ≥ 98% |
| Direction correct | ≥ 97% |
| Wrong amount accepted (hallucination that passes validation) | 0 |
| OTP / promo marked financial | ≤ 1% |
| Query plans that parse and match intent | ≥ 90% |

Check the converter and bundler APIs against the pinned versions in `requirements.txt` before a release; both
libraries move quickly.
