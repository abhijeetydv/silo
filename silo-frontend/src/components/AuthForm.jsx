import { useState } from "react";
import api from "../api/client";
import SiloLogo from "./SiloLogo";

const ROLE_SPECS = [
  { code: "01", role: "INTERN", scope: "INTERN CHUNKS ONLY", desc: "Local setup & onboarding" },
  { code: "02", role: "BACKEND", scope: "INTERN + BACKEND", desc: "Internal APIs & staging" },
  { code: "03", role: "ADMIN", scope: "ALL + INGESTION", desc: "Prod runbooks & uploads" },
];

export default function AuthForm({ onAuthSuccess }) {
  const [mode, setMode] = useState("login");
  const [name, setName] = useState("");
  const [email, setEmail] = useState("");
  const [password, setPassword] = useState("");
  const [role, setRole] = useState("INTERN");
  const [error, setError] = useState("");
  const [loading, setLoading] = useState(false);

  async function handleSubmit(e) {
    e.preventDefault();
    setError("");
    setLoading(true);
    try {
      const endpoint = mode === "login" ? "/api/auth/login" : "/api/auth/register";
      const payload =
        mode === "login" ? { email, password } : { name, email, password, role };
      const { data } = await api.post(endpoint, payload);
      onAuthSuccess(data);
    } catch (err) {
      const msg = err.response?.data?.message || err.response?.data?.error || "Authentication failed";
      setError(msg);
    } finally {
      setLoading(false);
    }
  }

  return (
    <div className="swiss-auth-shell">
      <header className="swiss-auth-topbar">
        <SiloLogo size={26} />
        <div className="mono-meta">
          <span>SYS // RBAC-RAG</span>
          <span className="meta-divider">/</span>
          <span>PGVECTOR ISOLATION</span>
        </div>
      </header>

      <div className="swiss-auth-grid">
        <section className="swiss-hero-pane">
          <div className="hero-kicker mono-meta">
            <span className="accent-square" />
            <span>00 — ZERO CROSS-ROLE LEAKAGE</span>
          </div>

          <h1 className="swiss-display">
            ROLE-ISOLATED
            <br />
            ENGINEERING
            <br />
            DOCS<span className="accent-dot">.</span>
          </h1>

          <p className="swiss-lead">
            Query internal runbooks with verifiable PostgreSQL citations. Permissions are enforced
            at vector retrieval before any context reaches the model.
          </p>

          <div className="role-matrix">
            <div className="matrix-header mono-meta">
              <span>ACCESS HIERARCHY</span>
              <span>RETRIEVAL SCOPE</span>
            </div>
            {ROLE_SPECS.map((item) => (
              <div key={item.role} className="matrix-row">
                <div className="matrix-role">
                  <span className="mono-meta muted">{item.code}</span>
                  <strong>{item.role}</strong>
                </div>
                <div className="matrix-scope">
                  <span className="mono-meta">{item.scope}</span>
                  <span className="matrix-desc">{item.desc}</span>
                </div>
              </div>
            ))}
          </div>
        </section>

        <section className="swiss-form-pane">
          <div className="form-pane-header mono-meta">
            <span>01 — CREDENTIAL GATE</span>
            <span>STATELESS JWT</span>
          </div>

          <div className="swiss-tabs">
            <button
              type="button"
              className={mode === "login" ? "active" : ""}
              onClick={() => {
                setMode("login");
                setError("");
              }}
            >
              <span className="mono-meta">01</span> SIGN IN
            </button>
            <button
              type="button"
              className={mode === "register" ? "active" : ""}
              onClick={() => {
                setMode("register");
                setError("");
              }}
            >
              <span className="mono-meta">02</span> REGISTER
            </button>
          </div>

          <form onSubmit={handleSubmit} className="swiss-form">
            {mode === "register" && (
              <label className="swiss-field">
                <span className="mono-meta">FULL_NAME</span>
                <input
                  type="text"
                  required
                  maxLength={100}
                  value={name}
                  onChange={(e) => setName(e.target.value)}
                  placeholder="Ada Lovelace"
                />
              </label>
            )}

            <label className="swiss-field">
              <span className="mono-meta">EMAIL_ADDRESS</span>
              <input
                type="email"
                required
                value={email}
                onChange={(e) => setEmail(e.target.value)}
                placeholder="engineer@company.com"
              />
            </label>

            <label className="swiss-field">
              <span className="mono-meta">PASSWORD</span>
              <input
                type="password"
                required
                minLength={6}
                value={password}
                onChange={(e) => setPassword(e.target.value)}
                placeholder="••••••••"
              />
            </label>

            {mode === "register" && (
              <div className="swiss-field">
                <span className="mono-meta">ACCESS_ROLE (DEMO)</span>
                <div className="role-selector">
                  {ROLE_SPECS.map((item) => (
                    <button
                      key={item.role}
                      type="button"
                      className={role === item.role ? "role-option active" : "role-option"}
                      onClick={() => setRole(item.role)}
                    >
                      <span className="mono-meta">{item.code}</span>
                      <strong>{item.role}</strong>
                    </button>
                  ))}
                </div>
              </div>
            )}

            {error && <div className="swiss-error mono-meta">ERR // {error}</div>}

            <button type="submit" className="swiss-submit-btn" disabled={loading}>
              <span>
                {loading
                  ? "VERIFYING..."
                  : mode === "login"
                  ? "AUTHENTICATE"
                  : "PROVISION ACCOUNT"}
              </span>
              <span aria-hidden="true">→</span>
            </button>
          </form>

          <div className="form-pane-footer mono-meta muted">
            <span>CHUNK-LEVEL RBAC</span>
            <span>X:01 Y:02</span>
          </div>
        </section>
      </div>
    </div>
  );
}
