import { Component, type ReactNode } from 'react';

/** Keeps the shell (menu, header) usable when one page fails to render, and explains it in the user's language. */
export class PageBoundary extends Component<{ title: string; message: string; retry: string; children: ReactNode }, { failed: boolean }> {
  state = { failed: false };
  static getDerivedStateFromError() { return { failed: true }; }
  componentDidCatch(error: unknown) { console.error('Page failed to render', error); }
  render() {
    if (!this.state.failed) return this.props.children;
    return (
      <div className="page-error">
        <header className="page-header"><h1 tabIndex={-1} id="page-title">{this.props.title}</h1></header>
        <div role="alert" className="notice error">{this.props.message} <button className="btn small" onClick={() => this.setState({ failed: false })}>{this.props.retry}</button></div>
      </div>
    );
  }
}
