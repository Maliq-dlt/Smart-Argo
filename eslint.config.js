import js from '@eslint/js'
import tseslint from 'typescript-eslint'
import globals from 'globals'
import hooks from 'eslint-plugin-react-hooks'
import refresh from 'eslint-plugin-react-refresh'

export default tseslint.config(
  // motion/: separate video projects with vendored libs, not part of the app
  { ignores: ['dist', 'dist-live', 'node_modules', '.tmp', '.remember/**', 'android/.tmp', 'android/.cache', 'android/**/build', 'design-previews', 'motion'] },
  js.configs.recommended,
  ...tseslint.configs.recommended,
  { files: ['**/*.{ts,tsx,js,mjs}'], languageOptions: { globals: { ...globals.browser, ...globals.node } },
    plugins: { 'react-hooks': hooks, 'react-refresh': refresh },
    rules: { ...hooks.configs.recommended.rules, 'react-refresh/only-export-components': ['warn', { allowConstantExport: true }] } },
  // the landing's render loop writes short `a && b()` statements
  { files: ['src/landing/*.js'], rules: { '@typescript-eslint/no-unused-expressions': 'off' } },
)
