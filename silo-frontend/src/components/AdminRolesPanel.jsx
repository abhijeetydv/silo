import { useEffect, useMemo, useState } from "react";
import {
  addRoleHierarchyEdge,
  createAdminRole,
  deleteAdminRole,
  extractApiError,
  fetchAdminRoles,
  fetchRoleHierarchyEdges,
  removeRoleHierarchyEdge,
  updateAdminRole,
} from "../api/client";

function buildHierarchyMaps(roles, edges) {
  const roleById = new Map(roles.map((r) => [r.id, r]));
  const directChildrenById = new Map();
  const directParentsById = new Map();

  for (const r of roles) {
    directChildrenById.set(r.id, []);
    directParentsById.set(r.id, []);
  }

  for (const edge of edges) {
    if (!directChildrenById.has(edge.parentRoleId)) {
      directChildrenById.set(edge.parentRoleId, []);
    }
    if (!directParentsById.has(edge.childRoleId)) {
      directParentsById.set(edge.childRoleId, []);
    }
    directChildrenById.get(edge.parentRoleId).push(edge.childRoleId);
    directParentsById.get(edge.childRoleId).push(edge.parentRoleId);
  }

  return { roleById, directChildrenById, directParentsById };
}

function collectReachableIds(startRoleId, adjacencyById) {
  const visited = new Set();
  const queue = [...(adjacencyById.get(startRoleId) || [])];
  const reachable = [];

  while (queue.length > 0) {
    const currentId = queue.shift();
    if (currentId === startRoleId || visited.has(currentId)) {
      continue;
    }
    visited.add(currentId);
    reachable.push(currentId);
    const nextIds = adjacencyById.get(currentId) || [];
    for (const nextId of nextIds) {
      if (!visited.has(nextId) && nextId !== startRoleId) {
        queue.push(nextId);
      }
    }
  }

  return reachable;
}

function getInheritedDescendantIds(startRoleId, directChildrenById) {
  return collectReachableIds(startRoleId, directChildrenById);
}

function getInheritedAncestorIds(startRoleId, directParentsById) {
  return collectReachableIds(startRoleId, directParentsById);
}

export default function AdminRolesPanel() {
  const [roles, setRoles] = useState([]);
  const [edges, setEdges] = useState([]);
  const [loading, setLoading] = useState(true);
  const [loadError, setLoadError] = useState("");

  const [showCreateForm, setShowCreateForm] = useState(false);
  const [createName, setCreateName] = useState("");
  const [createDisplayName, setCreateDisplayName] = useState("");
  const [createIsAdmin, setCreateIsAdmin] = useState(false);
  const [creating, setCreating] = useState(false);

  const [editingRoleId, setEditingRoleId] = useState(null);
  const [editingDisplayName, setEditingDisplayName] = useState("");
  const [savingEditId, setSavingEditId] = useState(null);

  const [confirmRoleAction, setConfirmRoleAction] = useState(null);
  const [roleActionBusyId, setRoleActionBusyId] = useState(null);

  const [parentRoleId, setParentRoleId] = useState("");
  const [childRoleId, setChildRoleId] = useState("");
  const [addingEdge, setAddingEdge] = useState(false);

  const [confirmRemoveEdge, setConfirmRemoveEdge] = useState(null);
  const [removingEdgeKey, setRemovingEdgeKey] = useState(null);

  const [status, setStatus] = useState("");
  const [error, setError] = useState("");

  async function loadHierarchyData({ silent = false } = {}) {
    if (!silent) {
      setLoading(true);
      setLoadError("");
    }
    try {
      const [rolesData, edgesData] = await Promise.all([
        fetchAdminRoles(),
        fetchRoleHierarchyEdges(),
      ]);
      setRoles(rolesData);
      setEdges(edgesData);
      if (silent) {
        setLoadError("");
      }
      return true;
    } catch (err) {
      const msg = extractApiError(
        err,
        "Failed to load roles and access hierarchy."
      );
      if (silent) {
        setError(msg);
      } else {
        setLoadError(msg);
      }
      return false;
    } finally {
      if (!silent) {
        setLoading(false);
      }
    }
  }

  useEffect(() => {
    loadHierarchyData();
  }, []);

  const activeRoles = useMemo(
    () => roles.filter((r) => r.active),
    [roles]
  );

  const linkableRoles = useMemo(
    () => activeRoles.filter((r) => !r.isImmutable),
    [activeRoles]
  );

  const { roleById, directChildrenById, directParentsById } = useMemo(
    () => buildHierarchyMaps(roles, edges),
    [roles, edges]
  );

  const existingEdgeSet = useMemo(() => {
    const set = new Set();
    for (const edge of edges) {
      set.add(`${edge.parentRoleId}:${edge.childRoleId}`);
    }
    return set;
  }, [edges]);

  const selectedParent = useMemo(
    () => activeRoles.find((r) => String(r.id) === String(parentRoleId)) || null,
    [activeRoles, parentRoleId]
  );

  const selectedChild = useMemo(
    () => activeRoles.find((r) => String(r.id) === String(childRoleId)) || null,
    [activeRoles, childRoleId]
  );

  const isSameRoleEdge =
    Boolean(parentRoleId) &&
    Boolean(childRoleId) &&
    String(parentRoleId) === String(childRoleId);

  const isDuplicateEdge =
    Boolean(parentRoleId) &&
    Boolean(childRoleId) &&
    existingEdgeSet.has(`${parentRoleId}:${childRoleId}`);

  const isNonAdminToAdminEdge =
    Boolean(selectedParent) &&
    Boolean(selectedChild) &&
    !selectedParent.isAdmin &&
    selectedChild.isAdmin;

  const isProtectedRoleEdge =
    Boolean(selectedParent?.isImmutable) || Boolean(selectedChild?.isImmutable);

  const canSubmitEdge =
    Boolean(parentRoleId) &&
    Boolean(childRoleId) &&
    !isProtectedRoleEdge &&
    !isSameRoleEdge &&
    !isDuplicateEdge &&
    !isNonAdminToAdminEdge &&
    !addingEdge;

  async function handleCreateRole(e) {
    e.preventDefault();
    const trimmedName = createName.trim();
    const trimmedDisplay = createDisplayName.trim();
    if (creating || !trimmedName || !trimmedDisplay) return;

    setCreating(true);
    setError("");
    setStatus("");
    let created;
    try {
      created = await createAdminRole({
        name: trimmedName,
        displayName: trimmedDisplay,
        isAdmin: createIsAdmin,
      });
    } catch (err) {
      setError(extractApiError(err, "Failed to create role."));
      setCreating(false);
      return;
    }

    const refreshed = await loadHierarchyData({ silent: true });
    if (refreshed) {
      setCreateName("");
      setCreateDisplayName("");
      setCreateIsAdmin(false);
      setShowCreateForm(false);
      setStatus(`Created role ${created.name}.`);
    } else {
      setStatus(
        `Created role ${created.name}, but refreshing the view failed. Displayed data may be stale.`
      );
    }
    setCreating(false);
  }

  function startEditingRole(role) {
    if (role.isImmutable) return;
    setError("");
    setStatus("");
    setEditingRoleId(role.id);
    setEditingDisplayName(role.displayName || "");
  }

  function cancelEditingRole() {
    setEditingRoleId(null);
    setEditingDisplayName("");
  }

  async function handleSaveDisplayName(role) {
    const trimmed = editingDisplayName.trim();
    if (savingEditId || !trimmed) return;

    setSavingEditId(role.id);
    setError("");
    setStatus("");
    let updated;
    try {
      updated = await updateAdminRole(role.id, { displayName: trimmed });
    } catch (err) {
      setError(extractApiError(err, `Failed to update ${role.name}.`));
      setSavingEditId(null);
      return;
    }

    const refreshed = await loadHierarchyData({ silent: true });
    if (refreshed) {
      setEditingRoleId(null);
      setEditingDisplayName("");
      setStatus(`Updated display name for ${updated.name}.`);
    } else {
      setStatus(
        `Updated display name for ${updated.name}, but refreshing the view failed. Displayed data may be stale.`
      );
    }
    setSavingEditId(null);
  }

  async function handleConfirmRoleAction() {
    if (!confirmRoleAction || roleActionBusyId) return;
    const { type, role } = confirmRoleAction;
    setRoleActionBusyId(role.id);
    setError("");
    setStatus("");

    let successMessage;
    try {
      if (type === "toggle-status") {
        const updated = await updateAdminRole(role.id, {
          active: confirmRoleAction.nextActive,
        });
        successMessage = `${updated.active ? "Reactivated" : "Deactivated"} role ${updated.name}`;
      } else if (type === "delete") {
        await deleteAdminRole(role.id);
        successMessage = `Deleted role ${role.name}`;
      }
    } catch (err) {
      const fallback =
        type === "delete"
          ? `Failed to delete role ${role.name}.`
          : `Failed to update status for ${role.name}.`;
      setError(extractApiError(err, fallback));
      setRoleActionBusyId(null);
      return;
    }

    const refreshed = await loadHierarchyData({ silent: true });
    if (refreshed) {
      if (type === "delete") {
        if (String(parentRoleId) === String(role.id)) setParentRoleId("");
        if (String(childRoleId) === String(role.id)) setChildRoleId("");
      }
      setConfirmRoleAction(null);
      setStatus(`${successMessage}.`);
    } else {
      setStatus(
        `${successMessage}, but refreshing the view failed. Displayed data may be stale.`
      );
    }
    setRoleActionBusyId(null);
  }

  async function handleAddEdge(e) {
    e.preventDefault();
    if (!canSubmitEdge) return;

    setAddingEdge(true);
    setError("");
    setStatus("");
    let added;
    try {
      added = await addRoleHierarchyEdge(
        Number(parentRoleId),
        Number(childRoleId)
      );
    } catch (err) {
      setError(extractApiError(err, "Failed to add access rule."));
      setAddingEdge(false);
      return;
    }

    const refreshed = await loadHierarchyData({ silent: true });
    if (refreshed) {
      setChildRoleId("");
      setStatus(
        `Added access rule ${added.parentRoleName} -> ${added.childRoleName}.`
      );
    } else {
      setStatus(
        `Added access rule ${added.parentRoleName} -> ${added.childRoleName}, but refreshing the view failed. Displayed data may be stale.`
      );
    }
    setAddingEdge(false);
  }

  async function handleConfirmRemoveEdge() {
    if (!confirmRemoveEdge || removingEdgeKey) return;
    const edgeKey = `${confirmRemoveEdge.parentRoleId}:${confirmRemoveEdge.childRoleId}`;
    setRemovingEdgeKey(edgeKey);
    setError("");
    setStatus("");

    const removed = confirmRemoveEdge;
    try {
      await removeRoleHierarchyEdge(
        removed.parentRoleId,
        removed.childRoleId
      );
    } catch (err) {
      setError(extractApiError(err, "Failed to remove access rule."));
      setRemovingEdgeKey(null);
      return;
    }

    const refreshed = await loadHierarchyData({ silent: true });
    if (refreshed) {
      setConfirmRemoveEdge(null);
      setStatus(
        `Removed access rule ${removed.parentRoleName} -> ${removed.childRoleName}.`
      );
    } else {
      setStatus(
        `Removed access rule ${removed.parentRoleName} -> ${removed.childRoleName}, but refreshing the view failed. Displayed data may be stale.`
      );
    }
    setRemovingEdgeKey(null);
  }

  function renderRoleLabel(roleId) {
    const role = roleById.get(roleId);
    if (!role) return `#${roleId}`;
    return role.active ? role.name : `${role.name} (inactive)`;
  }

  return (
    <section
      className="admin-panel"
      aria-label="Admin role and hierarchy management"
    >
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

      <div className="panel-card">
        <div className="panel-header">
          <div>
            <h2>Role Management</h2>
            <p className="muted">
              Create persistent roles, manage display names and lifecycle
              status, and configure administrative authority.
            </p>
          </div>
          <div className="admin-actions-row">
            <span className="role-badge role-admin">ADMIN ONLY</span>
            <button
              type="button"
              className="primary-btn"
              onClick={() => {
                setError("");
                setStatus("");
                setShowCreateForm((prev) => !prev);
              }}
            >
              {showCreateForm ? "Close Form" : "Create Role"}
            </button>
          </div>
        </div>

        {showCreateForm && (
          <form
            className="admin-create-form"
            onSubmit={handleCreateRole}
            aria-label="Create role"
          >
            <div className="admin-create-fields">
              <label>
                <span>Role Name</span>
                <input
                  type="text"
                  value={createName}
                  onChange={(e) => setCreateName(e.target.value)}
                  placeholder="ENGINEERING_LEAD"
                  maxLength={64}
                  required
                  disabled={creating}
                />
              </label>
              <label>
                <span>Display Name</span>
                <input
                  type="text"
                  value={createDisplayName}
                  onChange={(e) => setCreateDisplayName(e.target.value)}
                  placeholder="Engineering Lead"
                  maxLength={100}
                  required
                  disabled={creating}
                />
              </label>
            </div>
            <label className="admin-actions-row">
              <input
                type="checkbox"
                checked={createIsAdmin}
                onChange={(e) => setCreateIsAdmin(e.target.checked)}
                disabled={creating}
              />
              <span>
                Administrator authority (<code>isAdmin</code>) — grants admin
                API access; does not bypass role access rules
              </span>
            </label>
            <div className="admin-create-actions">
              <span className="muted mono-meta">
                Role names are normalized and persisted up to 64 characters.
              </span>
              <button
                type="submit"
                className="primary-btn"
                disabled={
                  creating || !createName.trim() || !createDisplayName.trim()
                }
              >
                {creating ? "Creating..." : "Create Role"}
              </button>
            </div>
          </form>
        )}

        {confirmRoleAction && (
          <div
            className={
              confirmRoleAction.type === "delete" ||
              (confirmRoleAction.type === "toggle-status" &&
                !confirmRoleAction.nextActive)
                ? "confirm-delete-banner"
                : "confirm-role-banner"
            }
            role="alert"
          >
            <span>
              {confirmRoleAction.type === "toggle-status" && (
                <>
                  {confirmRoleAction.nextActive ? "Reactivate" : "Deactivate"}{" "}
                  role <strong>{confirmRoleAction.role.name}</strong>?
                  {!confirmRoleAction.nextActive &&
                    " Deactivating does NOT automatically remove hierarchy edges."}
                </>
              )}
              {confirmRoleAction.type === "delete" && (
                <>
                  Permanently delete role{" "}
                  <strong>{confirmRoleAction.role.name}</strong>? Deletion
                  fails if the role has assigned users, documents, or hierarchy
                  edges.
                </>
              )}
            </span>
            <div className="confirm-delete-actions">
              <button
                type="button"
                className="ghost-btn"
                disabled={roleActionBusyId === confirmRoleAction.role.id}
                onClick={() => setConfirmRoleAction(null)}
              >
                Cancel
              </button>
              <button
                type="button"
                className={
                  confirmRoleAction.type === "delete"
                    ? "danger-btn"
                    : "primary-btn"
                }
                disabled={roleActionBusyId === confirmRoleAction.role.id}
                onClick={handleConfirmRoleAction}
              >
                {roleActionBusyId === confirmRoleAction.role.id
                  ? "Processing..."
                  : confirmRoleAction.type === "delete"
                    ? "Delete Role"
                    : "Confirm"}
              </button>
            </div>
          </div>
        )}

        {loading && <p className="muted">Loading roles and hierarchy...</p>}

        {!loading && loadError && (
          <div className="error-banner docs-load-error" role="alert">
            <span>{loadError}</span>
            <button
              type="button"
              className="ghost-btn"
              onClick={() => loadHierarchyData()}
            >
              Retry
            </button>
          </div>
        )}

        {!loading && !loadError && roles.length === 0 && (
          <p className="muted">No roles found.</p>
        )}

        {!loading && !loadError && roles.length > 0 && (
          <div className="docs-table-wrap">
            <table className="docs-table">
              <thead>
                <tr>
                  <th>Role</th>
                  <th>Display Name</th>
                  <th>Authority</th>
                  <th>Status</th>
                  <th>Actions</th>
                </tr>
              </thead>
              <tbody>
                {roles.map((r) => {
                  const isBusy =
                    roleActionBusyId === r.id || savingEditId === r.id;
                  const isEditing = editingRoleId === r.id;

                  return (
                    <tr key={r.id}>
                      <td>
                        <span
                          className={`role-badge ${
                            r.isAdmin ? "role-admin" : ""
                          }`}
                        >
                          {r.name}
                        </span>
                      </td>
                      <td>
                        {isEditing ? (
                          <div className="inline-edit-row">
                            <input
                              type="text"
                              aria-label={`Display name for ${r.name}`}
                              value={editingDisplayName}
                              onChange={(e) =>
                                setEditingDisplayName(e.target.value)
                              }
                              maxLength={100}
                              disabled={savingEditId === r.id}
                            />
                            <button
                              type="button"
                              className="primary-btn"
                              disabled={
                                savingEditId === r.id ||
                                !editingDisplayName.trim()
                              }
                              onClick={() => handleSaveDisplayName(r)}
                            >
                              {savingEditId === r.id ? "Saving..." : "Save"}
                            </button>
                            <button
                              type="button"
                              className="ghost-btn"
                              disabled={savingEditId === r.id}
                              onClick={cancelEditingRole}
                            >
                              Cancel
                            </button>
                          </div>
                        ) : (
                          <div className="inline-edit-row">
                            <span>{r.displayName || r.name}</span>
                            {!r.isImmutable && (
                              <button
                                type="button"
                                className="ghost-btn"
                                disabled={isBusy}
                                onClick={() => startEditingRole(r)}
                              >
                                Edit
                              </button>
                            )}
                          </div>
                        )}
                      </td>
                      <td>
                        <span
                          className={`authority-badge ${
                            r.isAdmin ? "admin" : ""
                          }`}
                        >
                          {r.isAdmin ? "ADMIN" : "Standard"}
                        </span>
                      </td>
                      <td>
                        <div className="admin-actions-row">
                          <span
                            className={`status-badge ${
                              r.active ? "active" : "inactive"
                            }`}
                          >
                            {r.active ? "Active" : "Inactive"}
                          </span>
                          {r.isImmutable && (
                            <span className="status-badge protected">
                              Protected
                            </span>
                          )}
                        </div>
                      </td>
                      <td>
                        {r.isImmutable ? (
                          <span className="muted">Protected</span>
                        ) : (
                          <div className="admin-actions-row">
                            <button
                              type="button"
                              className="ghost-btn"
                              disabled={isBusy}
                              onClick={() => {
                                setError("");
                                setStatus("");
                                setConfirmRoleAction({
                                  type: "toggle-status",
                                  role: r,
                                  nextActive: !r.active,
                                });
                              }}
                            >
                              {r.active ? "Deactivate" : "Reactivate"}
                            </button>
                            <button
                              type="button"
                              className="danger-btn"
                              disabled={isBusy}
                              onClick={() => {
                                setError("");
                                setStatus("");
                                setConfirmRoleAction({
                                  type: "delete",
                                  role: r,
                                });
                              }}
                            >
                              Delete
                            </button>
                          </div>
                        )}
                      </td>
                    </tr>
                  );
                })}
              </tbody>
            </table>
          </div>
        )}
      </div>

      <div className="panel-card">
        <div className="panel-header">
          <div>
            <h2>Role Access</h2>
            <p className="muted">
              When <strong>Role A</strong> is connected to{" "}
              <strong>Role B</strong>, Role A can access documents assigned to
              Role B, as well as documents belonging to its descendants.
              Administrator authority (<code>isAdmin</code>) is separate from
              document visibility and does not bypass role access rules.
            </p>
          </div>
        </div>

        {!loading && !loadError && (
          <>
            <form
              className="admin-create-form"
              onSubmit={handleAddEdge}
              aria-label="Add role access rule"
            >
              <div className="admin-create-fields">
                <label>
                  <span>Role that gets access</span>
                  <select
                    value={parentRoleId}
                    onChange={(e) => {
                      setParentRoleId(e.target.value);
                      setError("");
                      setStatus("");
                    }}
                    disabled={addingEdge || linkableRoles.length < 2}
                  >
                    <option value="">Select role that gets access...</option>
                    {activeRoles.map((r) => (
                      <option
                        key={r.id}
                        value={r.id}
                        disabled={Boolean(r.isImmutable)}
                      >
                        {r.name}
                        {r.isAdmin ? " (ADMIN)" : ""}
                        {r.isImmutable ? " — protected showcase role" : ""}
                      </option>
                    ))}
                  </select>
                </label>
                <label>
                  <span>Role whose documents become accessible</span>
                  <select
                    value={childRoleId}
                    onChange={(e) => {
                      setChildRoleId(e.target.value);
                      setError("");
                      setStatus("");
                    }}
                    disabled={addingEdge || linkableRoles.length < 2}
                  >
                    <option value="">Select target role...</option>
                    {activeRoles.map((r) => {
                      const sameAsParent =
                        String(r.id) === String(parentRoleId);
                      const alreadyLinked =
                        Boolean(parentRoleId) &&
                        existingEdgeSet.has(`${parentRoleId}:${r.id}`);
                      const invalidAuthorityEdge =
                        Boolean(selectedParent) &&
                        !selectedParent.isAdmin &&
                        r.isAdmin;
                      const isProtected = Boolean(r.isImmutable);

                      return (
                        <option
                          key={r.id}
                          value={r.id}
                          disabled={
                            isProtected ||
                            sameAsParent ||
                            alreadyLinked ||
                            invalidAuthorityEdge
                          }
                        >
                          {r.name}
                          {r.isAdmin ? " (ADMIN)" : ""}
                          {isProtected ? " — protected showcase role" : ""}
                          {!isProtected && alreadyLinked
                            ? " — already connected"
                            : ""}
                          {!isProtected && invalidAuthorityEdge
                            ? " — standard role cannot access admin docs"
                            : ""}
                        </option>
                      );
                    })}
                  </select>
                </label>
              </div>
              <div className="admin-create-actions">
                <span className="muted mono-meta">
                  {isProtectedRoleEdge &&
                    "Protected showcase roles cannot be linked in new rules."}
                  {!isProtectedRoleEdge &&
                    isSameRoleEdge &&
                    "Select two different roles."}
                  {!isProtectedRoleEdge &&
                    !isSameRoleEdge &&
                    isDuplicateEdge &&
                    "This access rule already exists."}
                  {!isProtectedRoleEdge &&
                    !isSameRoleEdge &&
                    !isDuplicateEdge &&
                    isNonAdminToAdminEdge &&
                    "A standard role cannot be granted access to an administrator role."}
                  {!isProtectedRoleEdge &&
                    !isSameRoleEdge &&
                    !isDuplicateEdge &&
                    !isNonAdminToAdminEdge &&
                    "Only active non-protected roles can be connected; protected showcase roles cannot be linked in new rules."}
                </span>
                <button
                  type="submit"
                  className="primary-btn"
                  disabled={!canSubmitEdge}
                >
                  {addingEdge ? "Adding..." : "Add Access Rule"}
                </button>
              </div>
            </form>

            {confirmRemoveEdge && (
              <div className="confirm-delete-banner" role="alert">
                <span>
                  Remove access rule{" "}
                  <strong>
                    {confirmRemoveEdge.parentRoleName} -&gt;{" "}
                    {confirmRemoveEdge.childRoleName}
                  </strong>
                  ? {confirmRemoveEdge.parentRoleName} will immediately lose
                  inherited read access through this connection.
                </span>
                <div className="confirm-delete-actions">
                  <button
                    type="button"
                    className="ghost-btn"
                    disabled={Boolean(removingEdgeKey)}
                    onClick={() => setConfirmRemoveEdge(null)}
                  >
                    Cancel
                  </button>
                  <button
                    type="button"
                    className="danger-btn"
                    disabled={Boolean(removingEdgeKey)}
                    onClick={handleConfirmRemoveEdge}
                  >
                    {removingEdgeKey ? "Removing..." : "Remove Rule"}
                  </button>
                </div>
              </div>
            )}

            <div>
              <h3>Access Rules ({edges.length})</h3>
              {edges.length === 0 ? (
                <p className="muted">
                  No access rules configured. Each role only sees documents
                  assigned directly to itself.
                </p>
              ) : (
                <ul className="dag-edge-list">
                  {edges.map((edge) => {
                    const edgeKey = `${edge.parentRoleId}:${edge.childRoleId}`;
                    return (
                      <li key={edgeKey} className="dag-edge-item">
                        <span>
                          <span className="role-badge">
                            {edge.parentRoleName}
                          </span>{" "}
                          <span className="dag-arrow">-&gt;</span>{" "}
                          <span className="role-badge">
                            {edge.childRoleName}
                          </span>{" "}
                          <span className="muted">
                            ({edge.parentRoleName} can access{" "}
                            {edge.childRoleName} docs)
                          </span>
                        </span>
                        {edge.isImmutable ? (
                          <span className="status-badge protected">
                            Protected
                          </span>
                        ) : (
                          <button
                            type="button"
                            className="danger-btn"
                            disabled={Boolean(removingEdgeKey)}
                            onClick={() => {
                              setError("");
                              setStatus("");
                              setConfirmRemoveEdge(edge);
                            }}
                          >
                            Remove
                          </button>
                        )}
                      </li>
                    );
                  })}
                </ul>
              )}
            </div>

            <div>
              <h3>Access Overview</h3>
              <p className="muted">
                Document visibility for each role, distinguishing direct access
                rules from inherited descendant access.
              </p>
              <div className="dag-grid">
                {roles.map((r) => {
                  const ancestorIds = getInheritedAncestorIds(
                    r.id,
                    directParentsById
                  );
                  const childIds = directChildrenById.get(r.id) || [];
                  const directChildSet = new Set(childIds);
                  const allDescendantIds = getInheritedDescendantIds(
                    r.id,
                    directChildrenById
                  );
                  const indirectDescendantIds = allDescendantIds.filter(
                    (id) => !directChildSet.has(id)
                  );

                  return (
                    <article
                      key={r.id}
                      className={`dag-node-card ${!r.active ? "inactive" : ""}`}
                    >
                      <div className="admin-actions-row">
                        <span
                          className={`role-badge ${
                            r.isAdmin ? "role-admin" : ""
                          }`}
                        >
                          {r.name}
                        </span>
                        <span
                          className={`authority-badge ${
                            r.isAdmin ? "admin" : ""
                          }`}
                        >
                          {r.isAdmin ? "ADMIN" : "Standard"}
                        </span>
                        <span
                          className={`status-badge ${
                            r.active ? "active" : "inactive"
                          }`}
                        >
                          {r.active ? "Active" : "Inactive"}
                        </span>
                        {r.isImmutable && (
                          <span className="status-badge protected">
                            Protected
                          </span>
                        )}
                      </div>
                      <div className="muted mono-meta">
                        {r.displayName || r.name}
                      </div>
                      <div className="access-detail-list">
                        <div className="access-detail-row">
                          <span className="access-detail-label">Own docs:</span>
                          <span className="mono-meta">{r.name}</span>
                        </div>
                        <div className="access-detail-row">
                          <span className="access-detail-label">
                            Direct access:
                          </span>
                          <span className="mono-meta">
                            {childIds.length > 0
                              ? childIds.map(renderRoleLabel).join(", ")
                              : "None"}
                          </span>
                        </div>
                        <div className="access-detail-row">
                          <span className="access-detail-label">
                            Inherited access:
                          </span>
                          <span className="mono-meta">
                            {indirectDescendantIds.length > 0
                              ? indirectDescendantIds
                                  .map(renderRoleLabel)
                                  .join(", ")
                              : "None"}
                          </span>
                        </div>
                        <div className="access-detail-row">
                          <span className="access-detail-label">
                            Accessible by:
                          </span>
                          <span className="mono-meta">
                            {ancestorIds.length > 0
                              ? ancestorIds.map(renderRoleLabel).join(", ")
                              : "None"}
                          </span>
                        </div>
                      </div>
                    </article>
                  );
                })}
              </div>
            </div>
          </>
        )}
      </div>
    </section>
  );
}
