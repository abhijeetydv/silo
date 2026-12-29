import { useEffect, useState } from "react";
import api from "../api/client";

export default function CitationDrawer({ citation, onClose }) {
  const [chunk, setChunk] = useState(null);
  const [error, setError] = useState("");
  const [loading, setLoading] = useState(false);

  useEffect(() => {
    if (!citation?.chunkId) return;
    let cancelled = false;
    setLoading(true);
    setError("");
    setChunk(null);

    api
      .get(`/api/docs/chunks/${citation.chunkId}`)
      .then(({ data }) => {
        if (!cancelled) setChunk(data);
      })
      .catch((err) => {
        if (!cancelled) {
          setError(err.response?.data?.message || "Unable to load source chunk.");
        }
      })
      .finally(() => {
        if (!cancelled) setLoading(false);
      });

    return () => {
      cancelled = true;
    };
  }, [citation?.chunkId]);

  useEffect(() => {
    if (!citation) return;
    function handleKeyDown(e) {
      if (e.key === "Escape") {
        onClose();
      }
    }
    window.addEventListener("keydown", handleKeyDown);
    return () => window.removeEventListener("keydown", handleKeyDown);
  }, [citation, onClose]);

  if (!citation) return null;

  return (
    <aside
      className="citation-drawer"
      role="dialog"
      aria-label={`Source verification for ${citation.fileName}`}
    >
      <div className="drawer-header">
        <div className="drawer-title-group">
          <h2>Source Chunk</h2>
          <span className="drawer-sub mono-meta">{citation.fileName}</span>
        </div>
        <button
          type="button"
          className="ghost-btn"
          onClick={onClose}
          aria-label="Close source verification drawer"
        >
          Close
        </button>
      </div>

      {loading && <p className="muted drawer-state">Loading chunk from PostgreSQL...</p>}
      {error && (
        <div className="error-banner" role="alert">
          {error}
        </div>
      )}

      {chunk && (
        <div className="drawer-body">
          <div className="drawer-meta">
            <span className={`role-badge role-${chunk.role.toLowerCase()}`}>
              Role: {chunk.role}
            </span>
            {chunk.sectionTitle && <span className="meta-tag">{chunk.sectionTitle}</span>}
            {chunk.chunkIndex !== null && (
              <span className="meta-tag mono-meta">Chunk #{chunk.chunkIndex}</span>
            )}
          </div>

          <pre className="chunk-content">{chunk.content}</pre>

          <div className="chunk-id-footer mono-meta">chunkId: {chunk.chunkId}</div>
        </div>
      )}
    </aside>
  );
}
