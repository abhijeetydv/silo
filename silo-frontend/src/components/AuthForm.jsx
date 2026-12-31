import { useEffect, useRef, useState } from "react";
import api, { extractApiError } from "../api/client";
import SiloLogo from "./SiloLogo";

const DEMO_ACCOUNTS = [
  { role: "INTERN", email: "intern@nero.dev" },
  { role: "BACKEND", email: "backend@nero.dev" },
  { role: "FRONTEND", email: "frontend@nero.dev" },
  { role: "ENGINEERING", email: "engineering@nero.dev" },
  { role: "PRODUCT", email: "product@nero.dev" },
  { role: "SUPPORT", email: "support@nero.dev" },
  { role: "DEVOPS", email: "devops@nero.dev" },
  { role: "SECURITY", email: "security@nero.dev" },
];

const DEMO_PASSWORD = import.meta.env.VITE_DEMO_PASSWORD?.trim() || "";

export default function AuthForm({
  onAuthSuccess,
  initialMessage = "",
  onClearInitialMessage,
  onBackToHome,
}) {
  const [email, setEmail] = useState("");
  const [password, setPassword] = useState("");
  const [showPassword, setShowPassword] = useState(false);
  const [error, setError] = useState("");
  const [loading, setLoading] = useState(false);
  const [copiedKey, setCopiedKey] = useState("");
  const [copyError, setCopyError] = useState("");
  const copyTimerRef = useRef(null);

  useEffect(() => {
    return () => {
      if (copyTimerRef.current) {
        clearTimeout(copyTimerRef.current);
      }
    };
  }, []);

  async function handleCopy(key, value) {
    if (!value) return;
    setCopyError("");
    try {
      if (!navigator.clipboard?.writeText) {
        throw new Error("Clipboard unavailable");
      }
      await navigator.clipboard.writeText(value);
      setCopiedKey(key);
      if (copyTimerRef.current) {
        clearTimeout(copyTimerRef.current);
      }
      copyTimerRef.current = setTimeout(() => {
        setCopiedKey("");
      }, 2000);
    } catch {
      setCopiedKey("");
      setCopyError("Unable to copy automatically. Please copy the value manually.");
    }
  }

  async function handleSubmit(e) {
    e.preventDefault();
    setError("");
    if (onClearInitialMessage) onClearInitialMessage();
    setLoading(true);
    try {
      const { data } = await api.post("/api/auth/login", { email, password });
      onAuthSuccess(data);
    } catch (err) {
      if (err.response?.status === 403 && !err.response?.data?.message && !err.response?.data?.error) {
        setError("Access denied. Your account may be deactivated or credentials expired.");
      } else {
        setError(extractApiError(err, "Authentication failed."));
      }
    } finally {
      setLoading(false);
    }
  }

  return (
    <div className="auth-shell">
      <main className="auth-split">
        <section className="demo-accounts-pane" aria-labelledby="demo-accounts-heading">
          <div className="demo-accounts-header">
            <span className="demo-eyebrow mono-meta">SHARED WORKSPACE ACCESS</span>
            <h1 id="demo-accounts-heading">Try Demo Accounts</h1>
            <p className="demo-accounts-subtitle">
              Copy any non-admin role email and the shared password below to explore Silo&apos;s
              role-isolated retrieval and citations.
            </p>
          </div>

          <div className="demo-password-row">
            <div className="demo-password-meta">
              <span className="demo-field-label mono-meta">SHARED DEMO PASSWORD</span>
              {DEMO_PASSWORD ? (
                <code className="demo-password-value">{DEMO_PASSWORD}</code>
              ) : (
                <span className="demo-password-missing">
                  Demo password is not configured for this environment.
                </span>
              )}
            </div>
            {DEMO_PASSWORD && (
              <button
                type="button"
                className={`ghost-btn demo-copy-btn ${copiedKey === "password" ? "copied" : ""}`}
                onClick={() => handleCopy("password", DEMO_PASSWORD)}
                aria-label="Copy shared demo password"
              >
                {copiedKey === "password" ? "Copied" : "Copy"}
              </button>
            )}
          </div>

          {copyError && (
            <div className="demo-copy-error" role="status">
              {copyError}
            </div>
          )}

          <div className="demo-accounts-grid">
            {DEMO_ACCOUNTS.map((account) => {
              const isCopied = copiedKey === account.email;
              return (
                <div key={account.email} className="demo-account-item">
                  <div className="demo-account-info">
                    <span className="demo-role-tag mono-meta">{account.role}</span>
                    <span className="demo-account-email" title={account.email}>
                      {account.email}
                    </span>
                  </div>
                  <button
                    type="button"
                    className={`ghost-btn demo-copy-btn ${isCopied ? "copied" : ""}`}
                    onClick={() => handleCopy(account.email, account.email)}
                    aria-label={`Copy ${account.email}`}
                  >
                    {isCopied ? "Copied" : "Copy"}
                  </button>
                </div>
              );
            })}
          </div>

          <div className="demo-disclosure" role="note">
            These are shared demo accounts. Conversations may be visible to other visitors. Do not
            enter personal or confidential information.
          </div>
        </section>

        <section className="auth-signin-column" aria-label="Sign in">
          <div className="auth-form-pane">
            <div className="auth-brand-header">
              <SiloLogo size={28} />
              <p className="auth-tagline">Your team&apos;s engineering knowledge, in one place.</p>
            </div>

            <form onSubmit={handleSubmit} className="auth-form">
              <label className="field-group">
                <span className="field-label">Email Address</span>
                <input
                  type="email"
                  required
                  autoComplete="email"
                  value={email}
                  onChange={(e) => setEmail(e.target.value)}
                  placeholder="engineer@company.com"
                />
              </label>

              <label className="field-group">
                <span className="field-label">Password</span>
                <div className="password-input-wrap">
                  <input
                    type={showPassword ? "text" : "password"}
                    required
                    autoComplete="current-password"
                    value={password}
                    onChange={(e) => setPassword(e.target.value)}
                    placeholder="••••••••"
                  />
                  <button
                    type="button"
                    className="password-toggle-btn"
                    onClick={() => setShowPassword((prev) => !prev)}
                    aria-label={showPassword ? "Hide password" : "Show password"}
                    aria-pressed={showPassword}
                  >
                    {showPassword ? "Hide" : "Show"}
                  </button>
                </div>
              </label>

              {initialMessage && !error && (
                <div className="error-banner" role="alert">
                  {initialMessage}
                </div>
              )}

              {error && (
                <div className="error-banner" role="alert">
                  {error}
                </div>
              )}

              <button type="submit" className="primary-btn auth-submit" disabled={loading}>
                {loading ? "Signing in..." : "Sign In"}
              </button>
            </form>

            {onBackToHome && (
              <button type="button" className="ghost-btn auth-back-link" onClick={onBackToHome}>
                ← Back to overview
              </button>
            )}
          </div>
        </section>
      </main>
    </div>
  );
}
