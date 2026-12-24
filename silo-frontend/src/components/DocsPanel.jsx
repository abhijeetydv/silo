import { useEffect, useState } from "react";
import api from "../api/client";

const ROLES = ["INTERN", "BACKEND", "ADMIN"];

export default function DocsPanel({ userRole }) {
  const [docs, setDocs] = useState([]);
  const [file, setFile] = useState(null);
  const [defaultRole, setDefaultRole] = useState("ADMIN");
  const [status, setStatus] = useState("");
  const [error, setError] = useState("");
  const [uploading, setUploading] = useState(false);

  const isAdmin = userRole === "ADMIN";

  async function loadDocs() {
    try {
      const { data } = await api.get("/api/docs");
      setDocs(data);
    } catch {
      setError("Failed to load documents.");
    }
  }

  useEffect(() => {
    loadDocs();
  }, []);

  async function handleUpload(e) {
    e.preventDefault();
    if (!file) return;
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
      setStatus(`Uploaded ${data.fileName} (${data.chunkCount} chunks indexed)`);
      setFile(null);
      e.target.reset();
      await loadDocs();
    } catch (err) {
      setError(err.response?.data?.message || "Upload failed.");
    } finally {
      setUploading(false);
    }
  }

  async function handleDelete(id) {
    setError("");
    try {
      await api.delete(`/api/docs/${id}`);
      await loadDocs();
    } catch {
      setError("Failed to delete document.");
    }
  }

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
              onChange={(e) => setFile(e.target.files?.[0] || null)}
              required
            />
            <select value={defaultRole} onChange={(e) => setDefaultRole(e.target.value)}>
              {ROLES.map((r) => (
                <option key={r} value={r}>Default: {r}</option>
              ))}
            </select>
            <button type="submit" className="primary-btn" disabled={uploading || !file}>
              {uploading ? "Indexing..." : "Upload & Index"}
            </button>
          </div>
          {status && <div className="success-banner">{status}</div>}
        </form>
      )}

      {error && <div className="error-banner">{error}</div>}

      <div className="docs-list-card">
        <h3>Accessible Documents ({docs.length})</h3>
        {docs.length === 0 ? (
          <p className="muted">No documents accessible to {userRole} yet.</p>
        ) : (
          <table className="docs-table">
            <thead>
              <tr>
                <th>File Name</th>
                <th>Default Role</th>
                <th>Chunks</th>
                <th>Uploaded</th>
                {isAdmin && <th />}
              </tr>
            </thead>
            <tbody>
              {docs.map((d) => (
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
                        onClick={() => handleDelete(d.id)}
                      >
                        Delete
                      </button>
                    </td>
                  )}
                </tr>
              ))}
            </tbody>
          </table>
        )}
      </div>
    </div>
  );
}
