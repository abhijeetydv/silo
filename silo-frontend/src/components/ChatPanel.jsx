import { useEffect, useRef, useState } from "react";
import Markdown from "react-markdown";
import remarkGfm from "remark-gfm";
import { streamChat } from "../api/client";

export default function ChatPanel({
  userName,
  userRole,
  conversationId,
  onConversationUpdated,
  messages,
  setMessages,
  selectedChunkId,
  onSelectCitation,
}) {
  const [question, setQuestion] = useState("");
  const [loading, setLoading] = useState(false);
  const abortControllerRef = useRef(null);
  const messagesEndRef = useRef(null);
  const textareaRef = useRef(null);

  useEffect(() => {
    return () => {
      abortControllerRef.current?.abort();
    };
  }, []);

  useEffect(() => {
    messagesEndRef.current?.scrollIntoView({ behavior: "smooth" });
  }, [messages]);

  useEffect(() => {
    function handleWindowKeyDown(e) {
      if (e.defaultPrevented || e.isComposing || e.keyCode === 229) return;
      if (e.metaKey || e.ctrlKey || e.altKey) return;
      if (e.key.length !== 1) return;

      const textarea = textareaRef.current;
      if (!textarea) return;
      if (document.activeElement === textarea) return;

      const activeEl = document.activeElement;
      if (
        activeEl &&
        activeEl !== document.body &&
        activeEl.closest('input, textarea, select, [contenteditable="true"], [role="dialog"]')
      ) {
        return;
      }

      const targetEl = e.target instanceof Element ? e.target : null;
      if (
        targetEl &&
        targetEl.closest('input, textarea, select, [contenteditable="true"], [role="dialog"]')
      ) {
        return;
      }

      if (selectedChunkId) return;

      e.preventDefault();
      textarea.focus();
      setQuestion((prev) => prev + e.key);
    }

    window.addEventListener("keydown", handleWindowKeyDown);
    return () => window.removeEventListener("keydown", handleWindowKeyDown);
  }, [selectedChunkId]);

  async function submitQuestion() {
    const trimmed = question.trim();
    if (!trimmed || loading) return;

    const history = messages
      .filter((msg) => !msg.streaming && !msg.error && msg.text && msg.text.trim())
      .slice(-6)
      .map((msg) => ({
        role: msg.sender === "user" ? "user" : "assistant",
        content: msg.text.trim(),
      }));

    const assistantId = `${Date.now()}-${Math.random().toString(36).slice(2)}`;
    const controller = new AbortController();
    abortControllerRef.current = controller;

    setMessages((prev) => [
      ...prev,
      { sender: "user", text: trimmed },
      {
        id: assistantId,
        sender: "assistant",
        text: "",
        citations: [],
        insufficientContext: false,
        status: null,
        streaming: true,
        error: false,
      },
    ]);
    setQuestion("");
    setLoading(true);
    requestAnimationFrame(() => textareaRef.current?.focus());

    const updateAssistant = (updater) => {
      setMessages((prev) =>
        prev.map((msg) => (msg.id === assistantId ? updater(msg) : msg))
      );
    };

    try {
      await streamChat(trimmed, {
        conversationId,
        history,
        signal: controller.signal,
        onToken: (chunk) => {
          updateAssistant((msg) => ({ ...msg, text: msg.text + chunk }));
        },
        onDone: (payload) => {
          updateAssistant((msg) => ({
            ...msg,
            text: payload.answer ?? msg.text,
            citations: payload.citations || [],
            insufficientContext: Boolean(payload.insufficientContext),
            status: payload.status || null,
            streaming: false,
            error: false,
          }));
          if (payload.conversationId) {
            onConversationUpdated?.(payload.conversationId);
          }
        },
        onError: (message) => {
          updateAssistant((msg) => ({
            ...msg,
            text: message || "Failed to generate response.",
            citations: [],
            insufficientContext: true,
            status: "INSUFFICIENT_INFORMATION",
            streaming: false,
            error: true,
          }));
        },
      });
    } catch (err) {
      if (err.name === "AbortError") {
        return;
      }
      const msg = err.message || "Failed to query Silo.";
      updateAssistant((prevMsg) => ({
        ...prevMsg,
        text: msg,
        citations: [],
        insufficientContext: true,
        status: "INSUFFICIENT_INFORMATION",
        streaming: false,
        error: true,
      }));
    } finally {
      if (abortControllerRef.current === controller) {
        abortControllerRef.current = null;
      }
      setLoading(false);
    }
  }

  function handleFormSubmit(e) {
    e.preventDefault();
    submitQuestion();
  }

  function handleKeyDown(e) {
    if (e.nativeEvent?.isComposing || e.isComposing || e.keyCode === 229) return;
    if (e.key === "Enter" && !e.shiftKey) {
      e.preventDefault();
      submitQuestion();
    }
  }

  const isEmpty = messages.length === 0;
  const greetingName = userName && userName.trim() ? userName.trim() : null;
  const greetingHeading = greetingName
    ? `Hey ${greetingName}! What are you working on today?`
    : "Hey there! What are you working on today?";

  return (
    <div className={`chat-panel ${isEmpty ? "chat-panel--empty" : "chat-panel--active"}`}>
      <div className="chat-scroll">
        <div className="chat-stream-container">
          <div className="chat-greeting" aria-hidden={!isEmpty}>
            <h2 className="greeting-heading">{greetingHeading}</h2>
            <p className="greeting-subtitle">
              Ask questions about your team&apos;s engineering documentation, systems, and
              runbooks.
            </p>
          </div>

          {messages.map((msg, idx) => (
            <article key={msg.id || idx} className={`chat-entry ${msg.sender}`}>
              {msg.sender === "user" ? (
                <div className="user-bubble">
                  <p className="message-text">{msg.text}</p>
                </div>
              ) : (
                <div className="assistant-entry">
                  {(msg.status === "ACCESS_RESTRICTED" ||
                    (msg.insufficientContext && !msg.streaming)) && (
                    <div className="assistant-meta mono-meta">
                      {msg.status === "ACCESS_RESTRICTED" ? (
                        <span className="status-pill danger">Access restricted</span>
                      ) : (
                        <span className="status-pill warning">Insufficient documentation</span>
                      )}
                    </div>
                  )}

                  {msg.streaming && !msg.text ? (
                    <div className="thinking-indicator" aria-live="polite">
                      <span>Thinking</span>
                      <span className="thinking-dots" aria-hidden="true">
                        <span />
                        <span />
                        <span />
                      </span>
                    </div>
                  ) : (
                    <div className="markdown-body">
                      <Markdown
                        remarkPlugins={[remarkGfm]}
                        components={{
                          a: ({ href, children }) => (
                            <a href={href} target="_blank" rel="noopener noreferrer">
                              {children}
                            </a>
                          ),
                          table: ({ node, ...props }) => (
                            <div className="markdown-table-wrap">
                              <table {...props} />
                            </div>
                          ),
                        }}
                      >
                        {msg.text}
                      </Markdown>
                    </div>
                  )}

                  {msg.citations?.length > 0 && (
                    <div className="citations-row" aria-label="Source citations">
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
                            {c.sectionTitle && (
                              <span className="chip-section">{c.sectionTitle}</span>
                            )}
                          </button>
                        );
                      })}
                    </div>
                  )}
                </div>
              )}
            </article>
          ))}
          <div ref={messagesEndRef} />
        </div>
      </div>

      <div className="composer-dock">
        <form onSubmit={handleFormSubmit} className="composer-form">
          <label htmlFor="silo-question-input" className="sr-only">
            Ask a question about your team&apos;s engineering documentation
          </label>
          <textarea
            ref={textareaRef}
            id="silo-question-input"
            rows={2}
            value={question}
            onChange={(e) => setQuestion(e.target.value)}
            onKeyDown={handleKeyDown}
            placeholder="Ask about systems, APIs, or runbooks..."
          />
          <div className="composer-actions">
            <span className="composer-helper">
              Scoped to your <strong>{userRole}</strong> documentation · Enter to send, Shift+Enter
              for new line
            </span>
            <button
              type="submit"
              className="primary-btn send-btn"
              disabled={loading || !question.trim()}
            >
              {loading ? "Streaming..." : "Send"}
            </button>
          </div>
        </form>
      </div>
    </div>
  );
}
