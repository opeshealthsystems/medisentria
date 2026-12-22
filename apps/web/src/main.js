import { jsx as _jsx } from "react/jsx-runtime";
import { StrictMode } from 'react';
import { createRoot } from 'react-dom/client';
import { createBrowserRouter, RouterProvider } from 'react-router-dom';
import { App } from './App';
import { SessionProvider } from './session';
import { initRuntimeConfig } from './runtimeConfig';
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
const router = createBrowserRouter([{ path: '*', element: _jsx(SessionProvider, { children: _jsx(App, {}) }) }]);
// Environment settings (from /config.js, already loaded by index.html) before anything reads them.
initRuntimeConfig();
createRoot(document.getElementById('root')).render(_jsx(StrictMode, { children: _jsx(RouterProvider, { router: router }) }));
