import { jsx as _jsx, jsxs as _jsxs } from "react/jsx-runtime";
import { Component } from 'react';
/** Keeps the shell (menu, header) usable when one page fails to render, and explains it in the user's language. */
export class PageBoundary extends Component {
    state = { failed: false };
    static getDerivedStateFromError() { return { failed: true }; }
    componentDidCatch(error) { console.error('Page failed to render', error); }
    render() {
        if (!this.state.failed)
            return this.props.children;
        return (_jsxs("div", { className: "page-error", children: [_jsx("header", { className: "page-header", children: _jsx("h1", { tabIndex: -1, id: "page-title", children: this.props.title }) }), _jsxs("div", { role: "alert", className: "notice error", children: [this.props.message, " ", _jsx("button", { className: "btn small", onClick: () => this.setState({ failed: false }), children: this.props.retry })] })] }));
    }
}
