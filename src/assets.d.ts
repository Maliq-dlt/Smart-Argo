// Vite's own declarations: stylesheets imported for their side effect, and `?url` imports that return the hashed public
// URL of a file (the self-hosted QR reader WASM). TypeScript 6 (the one inside VS Code) checks side-effect imports, so
// without this every `import './x.css'` reads as a missing module there.
/// <reference types="vite/client" />
