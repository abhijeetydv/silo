import { useCallback, useEffect, useState } from "react";
import api, { extractApiError, fetchAdminRoles } from "../api/client";

export default function DocsPanel({ userRole }) {
  const [docs, setDocs] = useState([]);
  const [loadingDocs, setLoadingDocs] = useState(true);
  const [loadError, setLoadError] = useState("");
  const [searchQuery, setSearchQuery] = useState("");

  const [roles, setRoles] = useState([]);
  const [rolesLoading, setRolesLoading] = useState(false);
  const [rolesError, setRolesError] = useState("");

  const [file, setFile] = useState(null);
  const [defaultRole, setDefaultRole] = useState("");
  const [status, setStatus] = useState("");
  const [error, setError] = useState("");
  const [uploading, setUploading] = useState(false);

  const [confirmDeleteDoc, setConfirmDeleteDoc] = useState(null);
  const [deletingId, setDeletingId] = useState(null);

  const isAdmin = userRole === "ADMIN";

  async function loadDocs() {
    setLoadingDocs(true);
    setLoadError("");
    try {
      const { data } = await api.get("/api/docs");
      setDocs(data);
    } catch (err) {
      setLoadError(extractApiError(err, "Failed to load documents."));
    } finally {
      setLoadingDocs(false);
    }
  }

  const loadRoles = useCallback(async () => {
    if (!isAdmin) return;
    setRolesLoading(true);
    setRolesError("");
    try {
      const data = await fetchAdminRoles();
      const active = data.filter((r) => r.active);
      setRoles(active);
      setDefaultRole((prev) =>
        prev && active.some((r) => r.name === prev) ? prev : ""
      );
    } catch (err) {
      setRoles([]);
      setRolesError(extractApiError(err, "Failed to load roles."));
    } finally {
      setRolesLoading(false);
    }
  }, [isAdmin]);

  useEffect(() => {
    loadDocs();
  }, []);

  useEffect(() => {
    if (isAdmin) {
      loadRoles();
    } else {
      setRoles([]);
      setRolesError("");
    }
  }, [isAdmin, loadRoles]);

  async function handleUpload(e) {
    e.preventDefault();
    if (!file || uploading) return;
    setError("");
    setStatus("");
    setUploading(true);

    try {
      const formData = new FormData();
      formData.append("file", file);
      if (defaultRole) {
        formData.append("defaultRole", defaultRole);
      }

      const { data } = await api.post("/api/docs/upload", formData, {
        headers: { "Content-Type": "multipart/form-data" },
      });
      setStatus(`Uploaded ${data.fileName} (${data.chunkCount} chunks indexed).`);
      setFile(null);
      setDefaultRole("");
      e.target.reset();
      await loadDocs();
    } catch (err) {
      setError(extractApiError(err, "Upload failed."));
    } finally {
      setUploading(false);
    }
  }

  async function handleConfirmDelete() {
    if (!confirmDeleteDoc || deletingId) return;
    const target = confirmDeleteDoc;
    setError("");
    setStatus("");
    setDeletingId(target.id);
    try {
      await api.delete(`/api/docs/${target.id}`);
      setConfirmDeleteDoc(null);
      setStatus(`Deleted ${target.fileName}.`);
      await loadDocs();
    } catch (err) {
      setError(extractApiError(err, `Failed to delete ${target.fileName}.`));
    } finally {
      setDeletingId(null);
    }
  }

  const normalizedQuery = searchQuery.trim().toLowerCase();
  const filteredDocs = normalizedQuery
    ? docs.filter((d) => d.fileName.toLowerCase().includes(normalizedQuery))
    : docs;

  return (
    <div className="docs-panel">
      {isAdmin && (
        <form onSubmit={handleUpload} className="panel-card upload-card">
          <div className="panel-header">
            <div>
              <h2>Ingest Document</h2>
              <p className="muted">
                Upload <code>.md</code> files. YAML frontmatter <code>access_role</code> overrides
                the fallback role when present.
              </p>
            </div>
          </div>

          <div className="upload-controls">
            <label className="sr-only" htmlFor="doc-upload-input">
              Select Markdown file
            </label>
            <input
              id="doc-upload-input"
              type="file"
              accept=".md"
              disabled={uploading}
              onChange={(e) => {
                setFile(e.target.files?.[0] || null);
                setError("");
                setStatus("");
              }}
              required
            />
            <label className="sr-only" htmlFor="doc-role-select">
              Fallback role
            </label>
            <select
              id="doc-role-select"
              value={defaultRole}
              disabled={uploading || rolesLoading}
              onChange={(e) => setDefaultRole(e.target.value)}
            >
              <option value="">
                {rolesLoading
                  ? "Loading roles..."
                  : rolesError
                  ? "Roles unavailable (use frontmatter access_role)"
                  : roles.length === 0
                  ? "No active roles available (use frontmatter access_role)"
                  : "Select fallback role (optional if access_role in frontmatter)"}
              </option>
              {roles.map((r) => (
                <option key={r.id ?? r.name} value={r.name}>
                  Fallback: {r.name}
                </option>
              ))}
            </select>
            <button type="submit" className="primary-btn" disabled={uploading || !file}>
              {uploading ? "Uploading & Indexing..." : "Upload & Index"}
            </button>
          </div>
          {rolesError && (
            <div className="error-banner docs-load-error" role="alert">
              <span>{rolesError}</span>
              <button type="button" className="ghost-btn" onClick={loadRoles}>
                Retry Roles
              </button>
            </div>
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
        </form>
      )}

      {!isAdmin && error && (
        <div className="error-banner" role="alert">
          {error}
        </div>
      )}
      {!isAdmin && status && (
        <div className="success-banner" role="status">
          {status}
        </div>
      )}

      <div className="panel-card docs-list-card">
        <div className="docs-list-header">
          <div className="docs-heading-group">
            <h2>Accessible Documents</h2>
            <span className="count-pill mono-meta">
              {normalizedQuery ? `${filteredDocs.length} / ${docs.length}` : docs.length}
            </span>
          </div>

          <div className="docs-search-bar">
            <input
              type="search"
              className="docs-search-input"
              placeholder="Filter by filename..."
              value={searchQuery}
              onChange={(e) => setSearchQuery(e.target.value)}
              aria-label="Search documents by filename"
            />
            {searchQuery && (
              <button
                type="button"
                className="ghost-btn"
                onClick={() => setSearchQuery("")}
              >
                Clear
              </button>
            )}
          </div>
        </div>

        {isAdmin && confirmDeleteDoc && (
          <div className="confirm-delete-banner" role="alert">
            <span>
              Delete <strong>{confirmDeleteDoc.fileName}</strong> and all of its indexed chunks?
            </span>
            <div className="confirm-delete-actions">
              <button
                type="button"
                className="ghost-btn"
                disabled={deletingId === confirmDeleteDoc.id}
                onClick={() => setConfirmDeleteDoc(null)}
              >
                Cancel
              </button>
              <button
                type="button"
                className="danger-btn"
                disabled={deletingId === confirmDeleteDoc.id}
                onClick={handleConfirmDelete}
              >
                {deletingId === confirmDeleteDoc.id ? "Deleting..." : "Confirm Delete"}
              </button>
            </div>
          </div>
        )}

        {loadingDocs ? (
          <p className="muted docs-state-msg">Loading accessible documents...</p>
        ) : loadError ? (
          <div className="error-banner docs-load-error" role="alert">
            <span>{loadError}</span>
            <button type="button" className="ghost-btn" onClick={loadDocs}>
              Retry
            </button>
          </div>
        ) : docs.length === 0 ? (
          <p className="muted docs-state-msg">No documents accessible to {userRole} yet.</p>
        ) : filteredDocs.length === 0 ? (
          <div className="docs-empty-filter">
            <p className="muted">No documents match &ldquo;{searchQuery.trim()}&rdquo;.</p>
            <button type="button" className="ghost-btn" onClick={() => setSearchQuery("")}>
              Clear search
            </button>
          </div>
        ) : (
          <div className="docs-table-wrap">
            <table className="docs-table">
              <thead>
                <tr>
                  <th>File Name</th>
                  <th>Role</th>
                  <th>Chunks</th>
                  <th>Uploaded</th>
                  {isAdmin && <th>Actions</th>}
                </tr>
              </thead>
              <tbody>
                {filteredDocs.map((d) => (
                  <tr key={d.id}>
                    <td className="doc-filename">
                      <div className="admin-actions-row">
                        <span>{d.fileName}</span>
                        {d.isImmutable && (
                          <span className="status-badge protected">
                            Protected
                          </span>
                        )}
                      </div>
                    </td>
                    <td>
                      <span className={`role-badge role-${d.defaultRole.toLowerCase()}`}>
                        {d.defaultRole}
                      </span>
                    </td>
                    <td className="mono-meta">{d.chunkCount}</td>
                    <td className="muted">{new Date(d.createdAt).toLocaleString()}</td>
                    {isAdmin && (
                      <td>
                        {d.isImmutable ? (
                          <span className="muted">Protected</span>
                        ) : (
                          <button
                            type="button"
                            className="danger-btn"
                            disabled={deletingId === d.id}
                            onClick={() => {
                              setError("");
                              setStatus("");
                              setConfirmDeleteDoc(d);
                            }}
                          >
                            {deletingId === d.id ? "Deleting..." : "Delete"}
                          </button>
                        )}
                      </td>
                    )}
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}
      </div>
    </div>
  );
}
