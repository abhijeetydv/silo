import { useCallback, useEffect, useRef, useState } from "react";
import { checkBackendHealth } from "../api/client";
import SiloLogo from "./SiloLogo";

const WARMUP_RETRY_DELAYS_MS = [4000, 8000, 15000];
const HEALTH_REQUEST_TIMEOUT_MS = 8000;

const CAPABILITIES = [
  {
    index: "01",
    title: "Role-Aware Document Access",
    description:
      "Directed acyclic role hierarchies filter vector retrieval before any prompt reaches the model, ensuring each user only retrieves authorized documentation.",
  },
  {
    index: "02",
    title: "Grounded Knowledge Retrieval",
    description:
      "Markdown engineering docs are chunked by section and indexed in pgvector with similarity thresholds and explicit abstention when evidence is absent.",
  },
  {
    index: "03",
    title: "Documentation-Backed Answers",
    description:
      "Streaming responses pair progressive Markdown output with verifiable source citations, document names, and section paths.",
  },
  {
    index: "04",
    title: "Engineering Docs & Runbook Search",
    description:
      "Centralized knowledge base for architecture guides, APIs, security policies, and operational runbooks with controlled account and role governance.",
  },
];

const STATUS_META = {
  checking: { label: "Checking backend", tone: "checking" },
  waking: { label: "Waking backend", tone: "waking" },
  available: { label: "Backend ready", tone: "available" },
  unavailable: { label: "Backend unavailable", tone: "unavailable" },
};

export default function HomePage({ onNavigateToLogin }) {
  const [backendStatus, setBackendStatus] = useState("checking");
  const retryTimerRef = useRef(null);
  const activeControllerRef = useRef(null);
  const mountedRef = useRef(true);

  const runWarmup = useCallback(() => {
    if (retryTimerRef.current) {
      clearTimeout(retryTimerRef.current);
      retryTimerRef.current = null;
    }
    if (activeControllerRef.current) {
      activeControllerRef.current.abort();
      activeControllerRef.current = null;
    }

    setBackendStatus("checking");

    const attemptCheck = async (attemptIndex) => {
      if (!mountedRef.current) return;

      const controller = new AbortController();
      activeControllerRef.current = controller;
      const timeoutId = setTimeout(() => controller.abort(), HEALTH_REQUEST_TIMEOUT_MS);

      try {
        await checkBackendHealth(controller.signal);
        clearTimeout(timeoutId);
        if (mountedRef.current) {
          setBackendStatus("available");
        }
      } catch {
        clearTimeout(timeoutId);
        if (!mountedRef.current) return;

        if (attemptIndex < WARMUP_RETRY_DELAYS_MS.length) {
          setBackendStatus("waking");
          const delay = WARMUP_RETRY_DELAYS_MS[attemptIndex];
          retryTimerRef.current = setTimeout(() => {
            attemptCheck(attemptIndex + 1);
          }, delay);
        } else {
          setBackendStatus("unavailable");
        }
      }
    };

    attemptCheck(0);
  }, []);

  useEffect(() => {
    mountedRef.current = true;
    runWarmup();
    return () => {
      mountedRef.current = false;
      if (retryTimerRef.current) {
        clearTimeout(retryTimerRef.current);
      }
      if (activeControllerRef.current) {
        activeControllerRef.current.abort();
      }
    };
  }, [runWarmup]);

  const statusInfo = STATUS_META[backendStatus] || STATUS_META.checking;

  return (
    <div className="home-shell">
      <header className="home-header">
        <div className="home-header-inner">
          <SiloLogo size={24} />
          <div className="home-header-actions">
            <div
              className={`home-status-pill ${statusInfo.tone}`}
              role="status"
              aria-live="polite"
            >
              <span className="home-status-dot" aria-hidden="true" />
              <span>{statusInfo.label}</span>
              {backendStatus === "unavailable" && (
                <button
                  type="button"
                  className="home-status-retry"
                  onClick={runWarmup}
                >
                  Retry
                </button>
              )}
            </div>
            <button
              type="button"
              className="primary-btn home-nav-cta"
              onClick={onNavigateToLogin}
            >
              Sign In
            </button>
          </div>
        </div>
      </header>

      <main className="home-main">
        <section className="home-hero" aria-labelledby="home-hero-title">
          <p className="home-eyebrow mono-meta">ENGINEERING KNOWLEDGE WORKSPACE</p>
          <h1 id="home-hero-title" className="home-hero-title">
            Role-isolated answers from your engineering documentation.
          </h1>
          <p className="home-hero-subtitle">
            Silo indexes Markdown architecture docs, API references, and operational runbooks,
            enforcing your organization&apos;s role hierarchy before any answer is generated.
          </p>
          <div className="home-hero-actions">
            <button
              type="button"
              className="primary-btn home-primary-cta"
              onClick={onNavigateToLogin}
            >
              Sign In to Workspace
            </button>
            <a href="#capabilities" className="ghost-btn home-secondary-cta">
              How Silo Works
            </a>
          </div>
        </section>

        <section className="home-problem" aria-labelledby="home-problem-title">
          <div className="home-section-header">
            <p className="home-eyebrow mono-meta">THE PROBLEM</p>
            <h2 id="home-problem-title">Knowledge retrieval without leaking privilege</h2>
          </div>
          <p className="home-problem-copy">
            Internal engineering documentation spans onboarding guides, backend internals, security
            incident procedures, and admin runbooks. Generic search and chat tools either surface
            restricted documents across teams or hallucinate answers without verifiable sources. Silo
            resolves role inheritance at retrieval time, grounds every answer in authorized chunks,
            and abstains when documentation does not support a claim.
          </p>
        </section>

        <section id="capabilities" className="home-capabilities" aria-labelledby="home-cap-title">
          <div className="home-section-header">
            <p className="home-eyebrow mono-meta">ARCHITECTURE</p>
            <h2 id="home-cap-title">Built for strict access boundaries</h2>
          </div>
          <div className="home-cap-grid">
            {CAPABILITIES.map((cap) => (
              <article key={cap.index} className="home-cap-card">
                <span className="home-cap-index mono-meta">{cap.index}</span>
                <h3>{cap.title}</h3>
                <p>{cap.description}</p>
              </article>
            ))}
          </div>
        </section>
      </main>

      <footer className="home-footer">
        <div className="home-footer-inner">
          <div className="home-footer-brand">
            <SiloLogo size={20} />
            <span className="muted">Role-aware engineering knowledge workspace.</span>
          </div>
          <span className="home-footer-meta">&copy; {new Date().getFullYear()} Silo</span>
        </div>
      </footer>
    </div>
  );
}
