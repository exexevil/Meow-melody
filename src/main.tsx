import {Component, type ErrorInfo, type ReactNode} from 'react';
import {createRoot} from 'react-dom/client';
import App from './App.tsx';
import './index.css';

type BoundaryState = {
  hasError: boolean;
};

class SiteErrorBoundary extends Component<{children: ReactNode}, BoundaryState> {
  state: BoundaryState = {hasError: false};

  static getDerivedStateFromError(): BoundaryState {
    return {hasError: true};
  }

  componentDidCatch(error: Error, info: ErrorInfo) {
    console.error('Meow Melody website failed to render.', error, info.componentStack);
  }

  render() {
    if (this.state.hasError) {
      return (
        <main className="site-runtime-error" role="alert">
          <div className="site-runtime-error__card">
            <span className="site-runtime-error__eyebrow">MEOW MELODY · WEBSITE</span>
            <h1>The page could not be displayed.</h1>
            <p>The website encountered a rendering error. Reload the page to try again, or open the project source directly.</p>
            <div className="site-runtime-error__actions">
              <button type="button" onClick={() => window.location.reload()}>Reload website</button>
              <a href="https://github.com/exexevil/Meow-melody">Open GitHub</a>
            </div>
          </div>
        </main>
      );
    }

    return this.props.children;
  }
}

const container = document.getElementById('root');

if (!container) {
  throw new Error('Required #root element was not found.');
}

createRoot(container).render(
  <SiteErrorBoundary>
    <App />
  </SiteErrorBoundary>,
);
