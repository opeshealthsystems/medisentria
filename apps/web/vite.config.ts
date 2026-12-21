import { defineConfig } from 'vitest/config';
import react from '@vitejs/plugin-react';

export default defineConfig({
  plugins: [react()],
  // A literal, so builds without the demo flag drop the fixture layer instead of shipping it.
  define: { 'import.meta.env.VITE_DEMO_DATA': JSON.stringify(process.env.VITE_DEMO_DATA === 'true' ? 'true' : 'false') },
  server: { proxy: { '/api': 'http://localhost:8080' } },
  preview: { proxy: { '/api': 'http://127.0.0.1:8080' } },
  test: { include: ['src/**/*.test.ts'] },
});
