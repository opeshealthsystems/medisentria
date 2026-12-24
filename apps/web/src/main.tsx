import { StrictMode } from 'react';
import { createRoot } from 'react-dom/client';
import { createBrowserRouter, RouterProvider } from 'react-router-dom';
import { App } from './App';
import { SessionProvider } from './session';
import { initRuntimeConfig } from './runtimeConfig';
import { addressLang, FRENCH_BASE } from './seo/address';
import '@fontsource-variable/inter';
import '@fontsource-variable/newsreader';
import '@fontsource-variable/newsreader/wght-italic.css';
import '@fontsource-variable/jetbrains-mono';
import './styles.css';
import './public.css';
import './landing-legacy.css';
import './landing.css';
import './auth.css';

// Environment settings (from /config.js, already loaded by index.html) before anything reads them.
const { demoUrl } = initRuntimeConfig();
// On the public website the French pages live under /fr. As the router's base, it is added to every link and hidden from every route.
const basename = demoUrl && addressLang(window.location.pathname) === 'fr' ? FRENCH_BASE : undefined;

// A data router is needed for navigation blocking (unsaved-changes warning); the app's own <Routes> still do all matching.
const router = createBrowserRouter([{ path: '*', element: <SessionProvider><App /></SessionProvider> }], { basename });

createRoot(document.getElementById('root')!).render(
  <StrictMode><RouterProvider router={router} /></StrictMode>,
);
