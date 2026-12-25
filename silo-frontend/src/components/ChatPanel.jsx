import { useState } from "react";
import Markdown from "react-markdown";
import api from "../api/client";

export default function ChatPanel({
  userRole,
  messages,
  setMessages,
  selectedChunkId,
  onSelectCitation,
}) {
  const [question, setQuestion] = useState("");
  const [loading, setLoading] = useState(false);

  async function handleAsk(e) {
    e.preventDefault();
    const trimmed = question.trim();
    if (!trimmed || loading) return;

    setMessages((prev) => [...prev, { sender: "user", text: trimmed }]);
    setQuestion("");
    setLoading(true);

    try {
      const { data } = await api.post("/api/chat", { question: trimmed });
      setMessages((prev) => [
        ...prev,
        {
          sender: "assistant",
          text: data.answer,
          citations: data.citations || [],
          insufficientContext: data.insufficientContext,
        },
      ]);
    } catch (err) {
      const msg = err.response?.data?.message || "Failed to query Silo.";
      setMessages((prev) => [
        ...prev,
        { sender: "assistant", text: msg, citations: [], insufficientContext: true },
      ]);
    } finally {
      setLoading(false);
    }
  }

  return (
    <div className="chat-panel">
      <div className="chat-messages">
        {messages.length === 0 && (
          <div className="empty-state">
            <h2>Ask anything in your {userRole} scope</h2>
            <p>
              Answers are retrieved strictly from chunks your <strong>{userRole}</strong> role is
              authorized to read. Click any citation chip to inspect the exact source chunk.
            </p>
          </div>
        )}

        {messages.map((msg, idx) => (
          <div key={idx} className={`message ${msg.sender}`}>
            <div className="message-bubble">
              {msg.sender === "assistant" ? (
                <div className="markdown-body">
                  <Markdown
                    components={{
                      a: ({ href, children }) => (
                        <a href={href} target="_blank" rel="noopener noreferrer">
                          {children}
                        </a>
                      ),
                    }}
                  >
                    {msg.text}
                  </Markdown>
                </div>
              ) : (
                <p className="message-text">{msg.text}</p>
              )}

              {msg.citations?.length > 0 && (
                <div className="citations-row">
                  {msg.citations.map((c) => {
                    const isSelected = c.chunkId === selectedChunkId;
                    return (
                      <button
                        key={c.chunkId}
                        type="button"
                        className={isSelected ? "citation-chip active" : "citation-chip"}
                        aria-pressed={isSelected}
                        aria-label={`Inspect citation from ${c.fileName}${
                          c.sectionTitle ? `, section ${c.sectionTitle}` : ""
                        }`}
                        onClick={() => onSelectCitation(c)}
                        title={c.snippet}
                      >
                        <span className="chip-file">{c.fileName}</span>
                        {c.sectionTitle && <span className="chip-sep">· {c.sectionTitle}</span>}
                      </button>
                    );
                  })}
                </div>
              )}
            </div>
          </div>
        ))}

        {loading && (
          <div className="message assistant">
            <div className="message-bubble muted">Searching authorized chunks...</div>
          </div>
        )}
      </div>

      <form onSubmit={handleAsk} className="chat-input-bar">
        <input
          type="text"
          value={question}
          onChange={(e) => setQuestion(e.target.value)}
          placeholder="Ask about setup, APIs, or runbooks..."
          disabled={loading}
        />
        <button type="submit" className="primary-btn" disabled={loading || !question.trim()}>
          Ask
        </button>
      </form>
    </div>
  );
}
