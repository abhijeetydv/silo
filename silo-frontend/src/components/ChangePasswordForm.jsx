import { useState } from "react";
import { changePassword } from "../api/client";
import SiloLogo from "./SiloLogo";

const PASSWORD_RULES = [
  {
    id: "length",
    label: "8–100 characters",
    test: (pw) => pw.length >= 8 && pw.length <= 100,
  },
  {
    id: "upper",
    label: "At least one uppercase letter",
    test: (pw) => /[A-Z]/.test(pw),
  },
  {
    id: "lower",
    label: "At least one lowercase letter",
    test: (pw) => /[a-z]/.test(pw),
  },
  {
    id: "digit",
    label: "At least one digit",
    test: (pw) => /[0-9]/.test(pw),
  },
  {
    id: "special",
    label: "At least one special character (non-letter, non-digit, non-whitespace)",
    test: (pw) => pw.length > 0 && /[^A-Za-z0-9\s]/.test(pw),
  },
  {
    id: "no-whitespace",
    label: "No whitespace",
    test: (pw) => pw.length > 0 && !/\s/.test(pw),
  },
];

function PasswordField({ id, label, value, onChange, show, onToggleShow, autoComplete, placeholder }) {
  return (
    <label className="field-group" htmlFor={id}>
      <span className="field-label">{label}</span>
      <div className="password-input-wrap">
        <input
          id={id}
          type={show ? "text" : "password"}
          required
          autoComplete={autoComplete}
          value={value}
          onChange={onChange}
          placeholder={placeholder}
        />
        <button
          type="button"
          className="password-toggle-btn"
          onClick={onToggleShow}
          aria-label={show ? `Hide ${label.toLowerCase()}` : `Show ${label.toLowerCase()}`}
          aria-pressed={show}
        >
          {show ? "Hide" : "Show"}
        </button>
      </div>
    </label>
  );
}

export default function ChangePasswordForm({ userEmail, onPasswordChanged, onSignOut }) {
  const [currentPassword, setCurrentPassword] = useState("");
  const [newPassword, setNewPassword] = useState("");
  const [confirmPassword, setConfirmPassword] = useState("");
  const [showCurrent, setShowCurrent] = useState(false);
  const [showNew, setShowNew] = useState(false);
  const [showConfirm, setShowConfirm] = useState(false);
  const [error, setError] = useState("");
  const [loading, setLoading] = useState(false);

  const ruleResults = PASSWORD_RULES.map((rule) => ({
    ...rule,
    met: rule.test(newPassword),
  }));
  const allPolicyMet = ruleResults.every((rule) => rule.met);

  async function handleSubmit(e) {
    e.preventDefault();
    setError("");

    if (!allPolicyMet) {
      setError("New password does not meet all security requirements.");
      return;
    }

    if (newPassword !== confirmPassword) {
      setError("New password and confirmation do not match.");
      return;
    }

    setLoading(true);
    try {
      const data = await changePassword(currentPassword, newPassword);
      setCurrentPassword("");
      setNewPassword("");
      setConfirmPassword("");
      onPasswordChanged(data);
    } catch (err) {
      const status = err.response?.status;
      const serverMsg = err.response?.data?.message || err.response?.data?.error;
      if (serverMsg) {
        setError(serverMsg);
      } else if (status === 401) {
        setError("Incorrect current temporary password.");
      } else if (status === 403) {
        setError("Your temporary password has expired or access is denied. Please sign out and contact an administrator.");
      } else {
        setError("Failed to update password. Please try again.");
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
          <p className="auth-tagline">
            Password change required for <strong>{userEmail}</strong> before accessing the workspace.
          </p>
        </div>

        <section className="auth-form-pane" aria-label="Change temporary password">
          <form onSubmit={handleSubmit} className="auth-form">
            <PasswordField
              id="current-temp-password"
              label="Current Temporary Password"
              value={currentPassword}
              onChange={(e) => setCurrentPassword(e.target.value)}
              show={showCurrent}
              onToggleShow={() => setShowCurrent((prev) => !prev)}
              autoComplete="current-password"
              placeholder="Enter temporary password"
            />

            <PasswordField
              id="new-password"
              label="New Password"
              value={newPassword}
              onChange={(e) => setNewPassword(e.target.value)}
              show={showNew}
              onToggleShow={() => setShowNew((prev) => !prev)}
              autoComplete="new-password"
              placeholder="Create a strong password"
            />

            <ul className="policy-checklist" aria-label="Password requirements">
              {ruleResults.map((rule) => (
                <li
                  key={rule.id}
                  className={`policy-item ${rule.met ? "met" : ""}`}
                >
                  <span aria-hidden="true">{rule.met ? "✓" : "•"}</span>
                  <span>{rule.label}</span>
                </li>
              ))}
            </ul>

            <PasswordField
              id="confirm-new-password"
              label="Confirm New Password"
              value={confirmPassword}
              onChange={(e) => setConfirmPassword(e.target.value)}
              show={showConfirm}
              onToggleShow={() => setShowConfirm((prev) => !prev)}
              autoComplete="new-password"
              placeholder="Re-enter new password"
            />

            {error && (
              <div className="error-banner" role="alert">
                {error}
              </div>
            )}

            <button type="submit" className="primary-btn auth-submit" disabled={loading}>
              {loading ? "Updating password..." : "Update Password & Continue"}
            </button>

            <button
              type="button"
              className="ghost-btn"
              onClick={onSignOut}
              disabled={loading}
            >
              Sign Out
            </button>
          </form>
        </section>
      </main>
    </div>
  );
}
