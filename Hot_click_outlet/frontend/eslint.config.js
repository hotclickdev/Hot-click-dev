import js from '@eslint/js'
import globals from 'globals'
import reactHooks from 'eslint-plugin-react-hooks'
import reactRefresh from 'eslint-plugin-react-refresh'
import security from 'eslint-plugin-security'
import tseslint from 'typescript-eslint'
import { defineConfig, globalIgnores } from 'eslint/config'

export default defineConfig([
  // public/para-negocios: landing estática (GSAP minificado + scripts de página), no es código de la app.
  globalIgnores(['dist', '../src/main/resources/static', 'public/para-negocios']),
  {
    files: ['**/*.{js,jsx}'],
    extends: [
      js.configs.recommended,
      reactHooks.configs.flat.recommended,
      reactRefresh.configs.vite,
    ],
    languageOptions: {
      globals: globals.browser,
      parserOptions: { ecmaFeatures: { jsx: true } },
    },
  },
  {
    files: ['**/*.{ts,tsx}'],
    extends: [
      js.configs.recommended,
      ...tseslint.configs.recommended,
      reactHooks.configs.flat.recommended,
      reactRefresh.configs.vite,
    ],
    languageOptions: {
      parser: tseslint.parser,
      globals: globals.browser,
    },
    // El prefijo `_` marca lo que se recibe o desestructura a propósito sin usarlo.
    rules: {
      '@typescript-eslint/no-unused-vars': ['error', { argsIgnorePattern: '^_', varsIgnorePattern: '^_' }],
    },
  },
  // Análisis de seguridad en modo aviso (punto 30): todas las reglas del plugin llegan como `warn`.
  {
    files: ['src/**/*.{js,jsx,ts,tsx}'],
    ignores: ['src/**/*.test.{ts,tsx}', 'src/__tests__/**'],
    ...security.configs.recommended,
    // Marca cualquier `obj[clave]`: casi todo son falsos positivos en TypeScript.
    rules: { ...security.configs.recommended.rules, 'security/detect-object-injection': 'off' },
  },
  {
    files: ['tests/**/*.{js,ts}', 'playwright.config.ts'],
    languageOptions: {
      globals: {
        ...globals.browser,
        ...globals.node,
      },
    },
  },
])
