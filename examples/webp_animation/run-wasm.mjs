// Node.js runner for the wasmJs example.
// Initializes the Emscripten libwebp module, then imports the Kotlin/Wasm
// executable (which auto-invokes main()).
import { initWebpKmp } from '@enaium/webp-kmp';

await initWebpKmp();
await import('./__KOTLIN_WASM_ENTRY__');
