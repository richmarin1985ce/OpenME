# OpenME — Open Model Experimentation

Independent free Android application. No required account, paid service or proprietary model provider.

## Architecture
Kotlin Android UI, collapsible agent sidebar, Room persistence, llama.cpp GGUF backend (planned), optional user-configured OpenAI-compatible endpoints. A bundled replaceable controller, OpenME Core, will be fine-tuned from a permissively licensed small base model (target 100–300M parameters, pending benchmarks). Controller outputs structured actions; deterministic runtime validates permissions, recursion, resource budgets and tool arguments. Local agents share model weights and execute serially on memory-constrained phones; remote agents may execute concurrently. No hidden paid fallback.

## Milestones
- [ ] Android shell and agent sidebar
- [ ] Native inference and model import
- [ ] Controller training dataset, training pipeline and evaluated weights
- [ ] Dynamic agent spawning and bounded scheduling
- [ ] Model catalog and license metadata
- [ ] Offline history and user-controlled networking
- [ ] Galaxy A16 benchmark and signed release

Controller weights and inference are not yet implemented. Do not represent mock responses as model output.
