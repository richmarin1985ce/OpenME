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

## Native text-chat integration (0.1 preview)
The application launcher is now the Java `OpenMEActivity`; the original Kotlin `MainActivity` agent-sidebar scaffold is preserved for the future agent UI. Local chat runs through a pinned llama.cpp CPU backend with one model loaded at a time. Public Hugging Face discovery reads live metadata, selects a single GGUF, pins the repository revision and validates byte count and SHA-256. Users can import compatible GGUF files and attach small text excerpts, save chat, and change memory-sensitive inference settings. History is app-private. No paid service or Endable branding.

- [x] Native inference and model import implemented.
- [x] Live model catalog and license metadata implemented.
- [x] Offline chat history and explicit model networking implemented.
- [ ] Physical Galaxy A16 runtime, latency and memory benchmark.
- [ ] Replaceable trained OpenME Core/controller, structured tool validation, agent spawning and shared scheduling. The real chat engine is not a substitute for a trained controller. No mock controller, model or automatic tools are shipped.

## 0.2 multi-model teams and conversation continuity

- Each `NativeEngine` instance now owns a separate model pointer, cancellation flag, and inference context. Backend init is once per process; model lifecycle operations are serialized while independent decode loops may run in parallel. No global stop flag crosses engines.
- User-configured agent profiles persist independently of models and chat thread storage. Solo uses the selected model, Consult fans out responsibilities and synthesizes findings, Relay passes each complete answer to the next agent. Actual generated text is the handoff. Responses that stop inside reasoning are not passed as complete findings. A coordinator is a selected normal chat model; no trained OpenME Core is implied.
- Consult allows at most two concurrent local contexts under a conservative available-RAM estimate. Devices below 5.5 GB total reported RAM, or with insufficient available memory, execute queue tasks serially. This is an estimate, not a hardware performance guarantee. At most four active agents per request; CPU threads are divided across concurrent workers.
- Each chat gets a separate atomically saved JSON file in private storage. User request is stored before inference; partial response updates and agent handoffs autosave during work; interrupted responses remain labeled and are excluded from later prompt history. The old single-chat preference is imported once when no session exists. Export is user-selected and separate from autosave.
- Rounded controls, agent setup, mode selector, expandable handoffs, model selection and conversation list reside in the functional OpenMEActivity. Original Kotlin agent scaffold remains intact.
