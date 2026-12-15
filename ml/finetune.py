"""LoRA fine-tune of Gemma 3 270M (instruction-tuned) on the generated conversations.

Picks bf16 on GPUs that have it (A100, L4) and plain fp32 on the free T4: Gemma 3 is unstable in fp16.
"""
import argparse, time
import torch
from datasets import load_dataset
from peft import LoraConfig
from trl import SFTConfig, SFTTrainer

BASE = "google/gemma-3-270m-it"


def main():
    ap = argparse.ArgumentParser(); ap.add_argument("--data", default="out/data"); ap.add_argument("--out", default="out/lora")
    ap.add_argument("--epochs", type=float, default=1); ap.add_argument("--batch", type=int, default=16); a = ap.parse_args()
    bf16 = torch.cuda.is_available() and torch.cuda.is_bf16_supported()
    ds = load_dataset("json", data_files={"train": f"{a.data}/train.jsonl", "validation": f"{a.data}/val.jsonl"})
    cfg = SFTConfig(
        output_dir=a.out, num_train_epochs=a.epochs, per_device_train_batch_size=a.batch, gradient_accumulation_steps=1,
        learning_rate=2e-4, lr_scheduler_type="cosine", warmup_ratio=0.03, logging_steps=50, eval_strategy="steps", eval_steps=400,
        per_device_eval_batch_size=a.batch, save_strategy="no", bf16=bf16, max_length=640, completion_only_loss=True,
        report_to="none", model_init_kwargs={"torch_dtype": torch.bfloat16 if bf16 else torch.float32, "attn_implementation": "eager"},
    )
    lora = LoraConfig(r=16, lora_alpha=32, lora_dropout=0.05, target_modules="all-linear", task_type="CAUSAL_LM")
    trainer = SFTTrainer(model=BASE, args=cfg, train_dataset=ds["train"], eval_dataset=ds["validation"], peft_config=lora)
    t = time.time()
    trainer.train()
    trainer.save_model(a.out)
    trainer.processing_class.save_pretrained(a.out)
    print(f"trained in {(time.time() - t) / 60:.0f} min ({'bf16' if bf16 else 'fp32'})")


if __name__ == "__main__":
    main()
