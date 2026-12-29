import { useState } from "react";
import api from "../api/client";
import SiloLogo from "./SiloLogo";

export default function AuthForm({ onAuthSuccess, initialMessage = "", onClearInitialMessage }) {
  const [email, setEmail] = useState("");
  const [password, setPassword] = useState("");
  const [showPassword, setShowPassword] = useState(false);
  const [error, setError] = useState("");
  const [loading, setLoading] = useState(false);

  async function handleSubmit(e) {
    e.preventDefault();
    setError("");
    if (onClearInitialMessage) onClearInitialMessage();
    setLoading(true);
    try {
      const { data } = await api.post("/api/auth/login", { email, password });
      onAuthSuccess(data);
    } catch (err) {
      const serverMsg = err.response?.data?.message || err.response?.data?.error;
      if (serverMsg) {
        setError(serverMsg);
      } else if (err.response?.status === 403) {
        setError("Access denied. Your account may be deactivated or credentials expired.");
      } else {
        setError("Authentication failed");
      }
    } finally {
      setLoading(false);
    }
  }

  return (
    <div className="auth-shell">
      <main className="auth-center">
        <div className="auth-brand-header">
          <SiloLogo size={28} />
          <p className="auth-tagline">Your team&apos;s engineering knowledge, in one place.</p>
        </div>

        <section className="auth-form-pane" aria-label="Sign in">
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
        </section>
      </main>
    </div>
  );
}
