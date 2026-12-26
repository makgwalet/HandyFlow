// CI: npm run lint:shared. Only the rule that keeps tables, dialogs and messages in the shared components. What was there before is counted per file in
// eslint-shared-baseline.json: a new one fails, and so does a count that is no longer true. After taking some away: npm run lint:shared:update.
import tseslint from 'typescript-eslint'
import { defineConfig, globalIgnores } from 'eslint/config'
import handyflow, { SHARED } from './scripts/eslint-shared-components.js'

export default defineConfig([
  globalIgnores(['dist', '**/*.test.tsx', '**/*.test.ts', ...SHARED]),
  {
    files: ['src/**/*.{ts,tsx}'],
    languageOptions: { parser: tseslint.parser, parserOptions: { ecmaFeatures: { jsx: true } } },
    // Comments cannot switch it off: the baseline is the only way to keep an old one.
    linterOptions: { noInlineConfig: true, reportUnusedDisableDirectives: 'off' },
    plugins: { handyflow },
    rules: { 'handyflow/shared-components': 'error' },
  },
])
