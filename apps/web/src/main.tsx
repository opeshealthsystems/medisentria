import { StrictMode } from 'react';
import { createRoot } from 'react-dom/client';
import { createBrowserRouter, RouterProvider } from 'react-router-dom';
import { App } from './App';
import { SessionProvider } from './session';
import './styles.css';
import './landing.css';
import './auth.css';

// A data router is needed for navigation blocking (unsaved-changes warning); the app's own <Routes> still do all matching.
const router = createBrowserRouter([{ path: '*', element: <SessionProvider><App /></SessionProvider> }]);

createRoot(document.getElementById('root')!).render(
  <StrictMode><RouterProvider router={router} /></StrictMode>,
);
