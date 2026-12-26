import js from '@eslint/js'
import globals from 'globals'
import reactHooks from 'eslint-plugin-react-hooks'
import reactRefresh from 'eslint-plugin-react-refresh'
import tseslint from 'typescript-eslint'
import { defineConfig, globalIgnores } from 'eslint/config'
import handyflow, { SHARED } from './scripts/eslint-shared-components.js'

export default defineConfig([
  globalIgnores(['dist']),
  {
    files: ['**/*.{ts,tsx}'],
    extends: [
      js.configs.recommended,
      tseslint.configs.recommended,
      reactHooks.configs.flat.recommended,
      reactRefresh.configs.vite,
    ],
    languageOptions: {
      globals: globals.browser,
    },
  },
  // A warning here, so that an editor shows it. eslint.shared.config.js is the one that CI stops on.
  { files: ['src/**/*.{ts,tsx}'], ignores: [...SHARED, '**/*.test.tsx'], plugins: { handyflow }, rules: { 'handyflow/shared-components': 'warn' } },
])
