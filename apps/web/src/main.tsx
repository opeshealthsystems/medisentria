import { StrictMode } from 'react';
import { createRoot } from 'react-dom/client';
import { createBrowserRouter, RouterProvider } from 'react-router-dom';
import { App } from './App';
import { SessionProvider } from './session';
import '@fontsource-variable/inter';
import '@fontsource-variable/newsreader';
import '@fontsource-variable/newsreader/wght-italic.css';
import '@fontsource-variable/jetbrains-mono';
import './styles.css';
import './public.css';
import './landing-legacy.css';
import './landing.css';
import './auth.css';

// A data router is needed for navigation blocking (unsaved-changes warning); the app's own <Routes> still do all matching.
const router = createBrowserRouter([{ path: '*', element: <SessionProvider><App /></SessionProvider> }]);

createRoot(document.getElementById('root')!).render(
  <StrictMode><RouterProvider router={router} /></StrictMode>,
);

// Demo builds only: a persistent notice on every page. The build flag is a constant, so other builds contain none of this.
if (import.meta.env.VITE_DEMO_DATA === 'true') {
  void import('./demo/mount').then((m) => m.mountDemoBanner());
}
