import { useEffect, useState } from "react";
import api from "../api/client";

const ROLES = ["INTERN", "BACKEND", "ADMIN"];

export default function DocsPanel({ userRole }) {
  const [docs, setDocs] = useState([]);
  const [loadingDocs, setLoadingDocs] = useState(true);
  const [loadError, setLoadError] = useState("");
  const [searchQuery, setSearchQuery] = useState("");

  const [file, setFile] = useState(null);
  const [defaultRole, setDefaultRole] = useState("ADMIN");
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
      setLoadError(
        err.response?.data?.message || err.response?.data?.error || "Failed to load documents."
      );
    } finally {
      setLoadingDocs(false);
    }
  }

  useEffect(() => {
    loadDocs();
  }, []);

  async function handleUpload(e) {
    e.preventDefault();
    if (!file || uploading) return;
    setError("");
    setStatus("");
    setUploading(true);

    try {
      const formData = new FormData();
      formData.append("file", file);
      formData.append("defaultRole", defaultRole);

      const { data } = await api.post("/api/docs/upload", formData, {
        headers: { "Content-Type": "multipart/form-data" },
      });
      setStatus(`Uploaded ${data.fileName} (${data.chunkCount} chunks indexed).`);
      setFile(null);
      e.target.reset();
      await loadDocs();
    } catch (err) {
      setError(err.response?.data?.message || err.response?.data?.error || "Upload failed.");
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
      setError(
        err.response?.data?.message || err.response?.data?.error || `Failed to delete ${target.fileName}.`
      );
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
        <form onSubmit={handleUpload} className="upload-card">
          <h3>Upload Runbook (.md or .pdf)</h3>
          <p className="muted">
            Use <code>&lt;!-- role: INTERN|BACKEND|ADMIN --&gt;</code> inside Markdown for
            mixed-permission sections. Untagged sections fall back to the default role.
          </p>
          <div className="upload-controls">
            <input
              type="file"
              accept=".md,.pdf"
              disabled={uploading}
              onChange={(e) => {
                setFile(e.target.files?.[0] || null);
                setError("");
                setStatus("");
              }}
              required
            />
            <select
              value={defaultRole}
              disabled={uploading}
              onChange={(e) => setDefaultRole(e.target.value)}
            >
              {ROLES.map((r) => (
                <option key={r} value={r}>Default: {r}</option>
              ))}
            </select>
            <button type="submit" className="primary-btn" disabled={uploading || !file}>
              {uploading ? "Uploading & Indexing..." : "Upload & Index"}
            </button>
          </div>
          {status && <div className="success-banner">{status}</div>}
          {error && <div className="error-banner">{error}</div>}
        </form>
      )}

      {!isAdmin && error && <div className="error-banner">{error}</div>}
      {!isAdmin && status && <div className="success-banner">{status}</div>}

      <div className="docs-list-card">
        <div className="docs-list-header">
          <h3>
            Accessible Documents ({normalizedQuery ? `${filteredDocs.length} of ${docs.length}` : docs.length})
          </h3>
          <div className="docs-search-bar">
            <input
              type="search"
              className="docs-search-input"
              placeholder="Search by filename..."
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
          <div className="error-banner docs-load-error">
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
                  <th>Default Role</th>
                  <th>Chunks</th>
                  <th>Uploaded</th>
                  {isAdmin && <th>Actions</th>}
                </tr>
              </thead>
              <tbody>
                {filteredDocs.map((d) => (
                  <tr key={d.id}>
                    <td>{d.fileName}</td>
                    <td>
                      <span className={`role-badge role-${d.defaultRole.toLowerCase()}`}>
                        {d.defaultRole}
                      </span>
                    </td>
                    <td>{d.chunkCount}</td>
                    <td>{new Date(d.createdAt).toLocaleString()}</td>
                    {isAdmin && (
                      <td>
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
