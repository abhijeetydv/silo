import { useEffect, useState } from "react";
import {
  createAdminUser,
  deleteAdminUser,
  fetchAdminRoles,
  fetchAdminUsers,
  extractApiError as formatApiError,
  getAdminUser,
  resetAdminUserPassword,
  updateAdminUserRole,
  updateAdminUserStatus,
} from "../api/client";

function formatTimestamp(value) {
  if (!value) return "—";
  const date = new Date(value);
  if (Number.isNaN(date.getTime())) return String(value);
  return date.toLocaleString();
}

export default function AdminUsersPanel({ currentUserEmail }) {
  const [users, setUsers] = useState([]);
  const [loading, setLoading] = useState(true);
  const [loadError, setLoadError] = useState("");

  const [roles, setRoles] = useState([]);
  const [rolesLoading, setRolesLoading] = useState(true);
  const [rolesError, setRolesError] = useState("");

  const [showCreateForm, setShowCreateForm] = useState(false);
  const [createName, setCreateName] = useState("");
  const [createEmail, setCreateEmail] = useState("");
  const [createRole, setCreateRole] = useState("");
  const [creating, setCreating] = useState(false);

  const [pendingRoles, setPendingRoles] = useState({});
  const [confirmAction, setConfirmAction] = useState(null);
  const [actionBusyId, setActionBusyId] = useState(null);

  const [oneTimeCredential, setOneTimeCredential] = useState(null);
  const [copiedCredential, setCopiedCredential] = useState(false);

  const [detailUser, setDetailUser] = useState(null);
  const [detailLoadingId, setDetailLoadingId] = useState(null);

  const [status, setStatus] = useState("");
  const [error, setError] = useState("");

  const activeRoles = roles.filter((r) => r.active);
  const activeNonAdminRoles = activeRoles.filter(
    (r) => !r.isAdmin && r.name !== "ADMIN"
  );

  async function loadUsers() {
    setLoading(true);
    setLoadError("");
    try {
      const data = await fetchAdminUsers();
      setUsers(data);
      const initialSelections = {};
      for (const u of data) {
        initialSelections[u.id] = u.role;
      }
      setPendingRoles(initialSelections);
    } catch (err) {
      setLoadError(formatApiError(err, "Failed to load users."));
    } finally {
      setLoading(false);
    }
  }

  async function loadRoles() {
    setRolesLoading(true);
    setRolesError("");
    try {
      const data = await fetchAdminRoles();
      setRoles(data);
      const active = data.filter((r) => r.active);
      const defaultRole =
        active.find((r) => !r.isAdmin && r.name !== "ADMIN") || active[0];
      setCreateRole((prev) =>
        prev && active.some((r) => r.name === prev)
          ? prev
          : defaultRole?.name || ""
      );
    } catch (err) {
      setRolesError(formatApiError(err, "Failed to load roles."));
    } finally {
      setRolesLoading(false);
    }
  }

  useEffect(() => {
    loadUsers();
    loadRoles();
    return () => {
      setOneTimeCredential(null);
    };
  }, []);

  function dismissCredentialModal() {
    setOneTimeCredential(null);
    setCopiedCredential(false);
  }

  async function handleCopyTemporaryPassword() {
    if (!oneTimeCredential?.temporaryPassword) return;
    try {
      await navigator.clipboard.writeText(oneTimeCredential.temporaryPassword);
      setCopiedCredential(true);
      setTimeout(() => setCopiedCredential(false), 2000);
    } catch {
      setError("Failed to copy temporary password to clipboard.");
    }
  }

  async function handleCreateUser(e) {
    e.preventDefault();
    if (creating || rolesLoading || Boolean(rolesError) || !createRole) return;
    setCreating(true);
    setError("");
    setStatus("");
    try {
      const result = await createAdminUser({
        name: createName.trim(),
        email: createEmail.trim(),
        role: createRole,
      });
      const createdUser = result.user;
      setUsers((prev) => [createdUser, ...prev]);
      setPendingRoles((prev) => ({
        ...prev,
        [createdUser.id]: createdUser.role,
      }));
      setCreateName("");
      setCreateEmail("");
      setShowCreateForm(false);
      setCopiedCredential(false);
      setOneTimeCredential({
        email: createdUser.email,
        temporaryPassword: result.temporaryPassword,
        expiresAt: createdUser.tempPasswordExpiresAt,
        action: "created",
      });
      setStatus(`Created account for ${createdUser.email}.`);
    } catch (err) {
      setError(formatApiError(err, "Failed to create user."));
    } finally {
      setCreating(false);
    }
  }

  async function handleViewDetails(userId) {
    if (detailLoadingId) return;
    setDetailLoadingId(userId);
    setError("");
    try {
      const details = await getAdminUser(userId);
      setDetailUser(details);
    } catch (err) {
      setError(formatApiError(err, "Failed to load user details."));
    } finally {
      setDetailLoadingId(null);
    }
  }

  async function handleConfirmAction() {
    if (!confirmAction || actionBusyId) return;
    const { type, user } = confirmAction;
    setActionBusyId(user.id);
    setError("");
    setStatus("");

    try {
      if (type === "role") {
        const updated = await updateAdminUserRole(user.id, confirmAction.nextRole);
        setUsers((prev) => prev.map((u) => (u.id === updated.id ? updated : u)));
        setPendingRoles((prev) => ({ ...prev, [updated.id]: updated.role }));
        if (detailUser?.id === updated.id) setDetailUser(updated);
        setStatus(`Updated ${updated.email} to ${updated.role}.`);
      } else if (type === "reset-password") {
        const result = await resetAdminUserPassword(user.id);
        const updated = result.user;
        setUsers((prev) => prev.map((u) => (u.id === updated.id ? updated : u)));
        if (detailUser?.id === updated.id) setDetailUser(updated);
        setCopiedCredential(false);
        setOneTimeCredential({
          email: updated.email,
          temporaryPassword: result.temporaryPassword,
          expiresAt: updated.tempPasswordExpiresAt,
          action: "reset",
        });
        setStatus(`Reset temporary password for ${updated.email}.`);
      } else if (type === "toggle-status") {
        const updated = await updateAdminUserStatus(
          user.id,
          confirmAction.nextActive
        );
        setUsers((prev) => prev.map((u) => (u.id === updated.id ? updated : u)));
        if (detailUser?.id === updated.id) setDetailUser(updated);
        setStatus(
          `${updated.active ? "Reactivated" : "Deactivated"} ${updated.email}.`
        );
      } else if (type === "delete") {
        await deleteAdminUser(user.id);
        setUsers((prev) => prev.filter((u) => u.id !== user.id));
        if (detailUser?.id === user.id) setDetailUser(null);
        setStatus(`Permanently deleted ${user.email}.`);
      }
      setConfirmAction(null);
    } catch (err) {
      const fallbacks = {
        role: `Failed to update role for ${user.email}.`,
        "reset-password": `Failed to reset password for ${user.email}.`,
        "toggle-status": `Failed to update status for ${user.email}.`,
        delete: `Failed to delete ${user.email}.`,
      };
      setError(formatApiError(err, fallbacks[type]));
    } finally {
      setActionBusyId(null);
    }
  }

  const normalizedSelf = (currentUserEmail || "").trim().toLowerCase();
  const canCreateUsers =
    !rolesLoading && !rolesError && activeRoles.length > 0;

  return (
    <section className="admin-panel" aria-label="Admin user account management">
      <div className="panel-card">
        <div className="panel-header">
          <div>
            <h2>User Account Management</h2>
            <p className="muted">
              Provision accounts, manage roles and status, and issue one-time
              temporary passwords. Role or status changes immediately invalidate
              active tokens.
            </p>
          </div>
          <div className="admin-actions-row">
            <span className="role-badge role-admin">ADMIN ONLY</span>
            <button
              type="button"
              className="primary-btn"
              disabled={!canCreateUsers && !showCreateForm}
              onClick={() => {
                setError("");
                setStatus("");
                setShowCreateForm((prev) => !prev);
              }}
            >
              {showCreateForm ? "Close Form" : "Create User"}
            </button>
          </div>
        </div>

        {rolesError && (
          <div className="error-banner docs-load-error" role="alert">
            <span>
              {rolesError} Account creation and role updates are disabled until
              roles load.
            </span>
            <button type="button" className="ghost-btn" onClick={loadRoles}>
              Retry Roles
            </button>
          </div>
        )}

        {showCreateForm && (
          <form
            className="admin-create-form"
            onSubmit={handleCreateUser}
            aria-label="Create user account"
          >
            <div className="admin-create-fields">
              <label>
                <span>Name</span>
                <input
                  type="text"
                  value={createName}
                  onChange={(e) => setCreateName(e.target.value)}
                  placeholder="Alex Rivera"
                  required
                  disabled={creating || !canCreateUsers}
                />
              </label>
              <label>
                <span>Email</span>
                <input
                  type="email"
                  value={createEmail}
                  onChange={(e) => setCreateEmail(e.target.value)}
                  placeholder="alex@company.com"
                  required
                  disabled={creating || !canCreateUsers}
                />
              </label>
              <label>
                <span>Role</span>
                <select
                  value={createRole}
                  onChange={(e) => setCreateRole(e.target.value)}
                  required
                  disabled={creating || !canCreateUsers}
                >
                  {activeRoles.map((r) => (
                    <option key={r.id ?? r.name} value={r.name}>
                      {r.name}
                    </option>
                  ))}
                </select>
              </label>
            </div>
            <div className="admin-create-actions">
              <span className="muted mono-meta">
                A one-time temporary password will be generated on creation.
              </span>
              <button
                type="submit"
                className="primary-btn"
                disabled={creating || !canCreateUsers || !createRole}
              >
                {creating ? "Creating..." : "Create Account"}
              </button>
            </div>
          </form>
        )}

        {status && (
          <div className="success-banner" role="status">
            {status}
          </div>
        )}
        {error && (
          <div className="error-banner" role="alert">
            {error}
          </div>
        )}

        {confirmAction && (
          <div
            className={
              confirmAction.type === "delete" ||
              (confirmAction.type === "toggle-status" &&
                !confirmAction.nextActive)
                ? "confirm-delete-banner"
                : "confirm-role-banner"
            }
            role="alert"
          >
            <span>
              {confirmAction.type === "role" && (
                <>
                  Change <strong>{confirmAction.user.email}</strong> from{" "}
                  <code>{confirmAction.user.role}</code> to{" "}
                  <code>{confirmAction.nextRole}</code>?
                </>
              )}
              {confirmAction.type === "reset-password" && (
                <>
                  Reset password for{" "}
                  <strong>{confirmAction.user.email}</strong>? This generates a
                  new one-time temporary password and invalidates active
                  sessions.
                </>
              )}
              {confirmAction.type === "toggle-status" && (
                <>
                  {confirmAction.nextActive ? "Reactivate" : "Deactivate"}{" "}
                  <strong>{confirmAction.user.email}</strong>?
                  {!confirmAction.nextActive &&
                    " They will no longer be able to sign in."}
                </>
              )}
              {confirmAction.type === "delete" && (
                <>
                  Permanently delete{" "}
                  <strong>{confirmAction.user.email}</strong>? This action
                  cannot be undone.
                </>
              )}
            </span>
            <div className="confirm-delete-actions">
              <button
                type="button"
                className="ghost-btn"
                disabled={actionBusyId === confirmAction.user.id}
                onClick={() => setConfirmAction(null)}
              >
                Cancel
              </button>
              <button
                type="button"
                className={
                  confirmAction.type === "delete" ? "danger-btn" : "primary-btn"
                }
                disabled={actionBusyId === confirmAction.user.id}
                onClick={handleConfirmAction}
              >
                {actionBusyId === confirmAction.user.id
                  ? "Processing..."
                  : confirmAction.type === "delete"
                    ? "Delete Permanently"
                    : "Confirm"}
              </button>
            </div>
          </div>
        )}

        {detailUser && (
          <div className="user-detail-card" aria-label="User account details">
            <div className="user-detail-header">
              <div>
                <h3>{detailUser.name || detailUser.email}</h3>
                <span className="muted mono-meta">{detailUser.email}</span>
              </div>
              <button
                type="button"
                className="ghost-btn"
                onClick={() => setDetailUser(null)}
              >
                Close Details
              </button>
            </div>
            <dl className="user-detail-grid">
              <div>
                <dt>User ID</dt>
                <dd className="mono-meta">{detailUser.id}</dd>
              </div>
              <div>
                <dt>Role</dt>
                <dd className="mono-meta">{detailUser.role}</dd>
              </div>
              <div>
                <dt>Admin</dt>
                <dd>{detailUser.isAdmin ? "Yes" : "No"}</dd>
              </div>
              <div>
                <dt>Status</dt>
                <dd>
                  <div className="admin-actions-row">
                    <span>{detailUser.active ? "Active" : "Inactive"}</span>
                    {detailUser.isImmutable && (
                      <span className="status-badge protected">Protected</span>
                    )}
                  </div>
                </dd>
              </div>
              <div>
                <dt>Password Reset Required</dt>
                <dd>{detailUser.mustChangePassword ? "Yes" : "No"}</dd>
              </div>
              <div>
                <dt>Temp Password Expires</dt>
                <dd className="mono-meta">
                  {formatTimestamp(detailUser.tempPasswordExpiresAt)}
                </dd>
              </div>
              <div>
                <dt>Created At</dt>
                <dd className="mono-meta">
                  {formatTimestamp(detailUser.createdAt)}
                </dd>
              </div>
              <div>
                <dt>Updated At</dt>
                <dd className="mono-meta">
                  {formatTimestamp(detailUser.updatedAt)}
                </dd>
              </div>
            </dl>
          </div>
        )}

        {loading ? (
          <p className="muted docs-state-msg">Loading users...</p>
        ) : loadError ? (
          <div className="error-banner docs-load-error" role="alert">
            <span>{loadError}</span>
            <button type="button" className="ghost-btn" onClick={loadUsers}>
              Retry
            </button>
          </div>
        ) : users.length === 0 ? (
          <p className="muted docs-state-msg">No users found.</p>
        ) : (
          <div className="docs-table-wrap">
            <table className="docs-table">
              <thead>
                <tr>
                  <th>Name</th>
                  <th>Email</th>
                  <th>Role</th>
                  <th>Status</th>
                  <th>Change Role</th>
                  <th>Actions</th>
                </tr>
              </thead>
              <tbody>
                {users.map((u) => {
                  const isSelf =
                    (u.email || "").trim().toLowerCase() === normalizedSelf;
                  const isAdminTarget = u.isAdmin || u.role === "ADMIN";
                  const selectedRole = pendingRoles[u.id] || u.role;
                  const unchanged = selectedRole === u.role;
                  const isBusy = actionBusyId === u.id || Boolean(actionBusyId);
                  const roleSelectDisabled =
                    isBusy ||
                    rolesLoading ||
                    Boolean(rolesError) ||
                    activeNonAdminRoles.length === 0;

                  return (
                    <tr key={u.id}>
                      <td>{u.name || "—"}</td>
                      <td className="doc-filename">{u.email}</td>
                      <td>
                        <div className="admin-actions-row">
                          <span
                            className={`role-badge role-${u.role.toLowerCase()}`}
                          >
                            {u.role}
                          </span>
                          {isAdminTarget && u.role !== "ADMIN" && (
                            <span className="role-badge role-admin">ADMIN</span>
                          )}
                        </div>
                      </td>
                      <td>
                        <div className="admin-actions-row">
                          <span
                            className={`status-badge ${
                              u.active ? "active" : "inactive"
                            }`}
                          >
                            {u.active ? "Active" : "Inactive"}
                          </span>
                          {u.isImmutable && (
                            <span className="status-badge protected">
                              Protected
                            </span>
                          )}
                          {u.mustChangePassword && (
                            <span className="status-badge pending-reset">
                              Password Reset Required
                            </span>
                          )}
                        </div>
                      </td>
                      <td>
                        {isAdminTarget || isSelf || u.isImmutable ? (
                          <span className="muted">Protected</span>
                        ) : (
                          <div className="admin-role-controls">
                            <select
                              aria-label={`Select role for ${u.email}`}
                              value={selectedRole}
                              disabled={roleSelectDisabled}
                              onChange={(e) => {
                                setPendingRoles((prev) => ({
                                  ...prev,
                                  [u.id]: e.target.value,
                                }));
                                setConfirmAction(null);
                                setError("");
                                setStatus("");
                              }}
                            >
                              {!activeNonAdminRoles.some(
                                (r) => r.name === selectedRole
                              ) && (
                                <option value={selectedRole}>
                                  {selectedRole}
                                </option>
                              )}
                              {activeNonAdminRoles.map((r) => (
                                <option key={r.id ?? r.name} value={r.name}>
                                  {r.name}
                                </option>
                              ))}
                            </select>
                            <button
                              type="button"
                              className="ghost-btn"
                              disabled={unchanged || roleSelectDisabled}
                              onClick={() => {
                                setError("");
                                setStatus("");
                                setConfirmAction({
                                  type: "role",
                                  user: u,
                                  nextRole: selectedRole,
                                });
                              }}
                            >
                              {actionBusyId === u.id ? "Saving..." : "Apply"}
                            </button>
                          </div>
                        )}
                      </td>
                      <td>
                        <div className="admin-actions-row">
                          <button
                            type="button"
                            className="ghost-btn"
                            disabled={detailLoadingId === u.id}
                            onClick={() => handleViewDetails(u.id)}
                          >
                            {detailLoadingId === u.id
                              ? "Loading..."
                              : "Details"}
                          </button>
                          {!isSelf && !u.isImmutable && (
                            <>
                              <button
                                type="button"
                                className="ghost-btn"
                                disabled={isBusy}
                                onClick={() => {
                                  setError("");
                                  setStatus("");
                                  setConfirmAction({
                                    type: "reset-password",
                                    user: u,
                                  });
                                }}
                              >
                                Reset Password
                              </button>
                              <button
                                type="button"
                                className="ghost-btn"
                                disabled={isBusy}
                                onClick={() => {
                                  setError("");
                                  setStatus("");
                                  setConfirmAction({
                                    type: "toggle-status",
                                    user: u,
                                    nextActive: !u.active,
                                  });
                                }}
                              >
                                {u.active ? "Deactivate" : "Reactivate"}
                              </button>
                              <button
                                type="button"
                                className="danger-btn"
                                disabled={isBusy}
                                onClick={() => {
                                  setError("");
                                  setStatus("");
                                  setConfirmAction({
                                    type: "delete",
                                    user: u,
                                  });
                                }}
                              >
                                Delete
                              </button>
                            </>
                          )}
                        </div>
                      </td>
                    </tr>
                  );
                })}
              </tbody>
            </table>
          </div>
        )}
      </div>

      {oneTimeCredential && (
        <div
          className="credential-modal-backdrop"
          role="dialog"
          aria-modal="true"
          aria-labelledby="credential-modal-title"
        >
          <div className="credential-modal">
            <div className="panel-header">
              <div>
                <h3 id="credential-modal-title">
                  {oneTimeCredential.action === "created"
                    ? "Account Created — Temporary Password"
                    : "Temporary Password Issued"}
                </h3>
                <p className="muted">
                  Share this one-time password securely with{" "}
                  <strong>{oneTimeCredential.email}</strong>.
                </p>
              </div>
              <button
                type="button"
                className="icon-btn"
                aria-label="Close temporary password dialog"
                onClick={dismissCredentialModal}
              >
                ×
              </button>
            </div>

            <div className="credential-box">
              <code>{oneTimeCredential.temporaryPassword}</code>
              <button
                type="button"
                className="ghost-btn"
                onClick={handleCopyTemporaryPassword}
              >
                {copiedCredential ? "Copied" : "Copy"}
              </button>
            </div>

            <p className="muted mono-meta">
              Expires: {formatTimestamp(oneTimeCredential.expiresAt)}
            </p>

            <div className="error-banner" role="note">
              This temporary password will not be displayed again after you
              close this dialog. The user must change it upon signing in.
            </div>

            <div className="confirm-delete-actions">
              <button
                type="button"
                className="primary-btn"
                onClick={dismissCredentialModal}
              >
                Done
              </button>
            </div>
          </div>
        </div>
      )}
    </section>
  );
}
