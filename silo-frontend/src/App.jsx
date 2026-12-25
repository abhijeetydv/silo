import { useEffect, useState } from "react";
import { getStoredAuth, setStoredAuth, setUnauthorizedHandler } from "./api/client";
import AuthForm from "./components/AuthForm";
import ChatPanel from "./components/ChatPanel";
import CitationDrawer from "./components/CitationDrawer";
import DocsPanel from "./components/DocsPanel";
import SiloLogo from "./components/SiloLogo";

export default function App() {
  const [auth, setAuth] = useState(() => getStoredAuth());
  const [tab, setTab] = useState("chat");
  const [messages, setMessages] = useState([]);
  const [selectedCitation, setSelectedCitation] = useState(null);
  const [sessionMessage, setSessionMessage] = useState("");

  useEffect(() => {
    setUnauthorizedHandler(() => {
      setAuth(null);
      setMessages([]);
      setSelectedCitation(null);
      setTab("chat");
      setSessionMessage("Session expired. Please sign in again.");
    });
    return () => setUnauthorizedHandler(null);
  }, []);

  function handleAuthSuccess(data) {
    setSessionMessage("");
    setStoredAuth(data);
    setAuth(data);
  }

  function handleLogout() {
    setSessionMessage("");
    setStoredAuth(null);
    setAuth(null);
    setMessages([]);
    setSelectedCitation(null);
  }

  if (!auth) {
    return (
      <AuthForm
        onAuthSuccess={handleAuthSuccess}
        initialMessage={sessionMessage}
        onClearInitialMessage={() => setSessionMessage("")}
      />
    );
  }

  return (
    <div className="app-shell">
      <header className="topbar">
        <div className="topbar-left">
          <SiloLogo size={24} />
          <nav className="nav-tabs">
            <button
              type="button"
              className={tab === "chat" ? "active" : ""}
              onClick={() => setTab("chat")}
            >
              Ask Silo
            </button>
            <button
              type="button"
              className={tab === "docs" ? "active" : ""}
              onClick={() => {
                setTab("docs");
                setSelectedCitation(null);
              }}
            >
              Knowledge Base
            </button>
          </nav>
        </div>

        <div className="topbar-right">
          <span className="user-email">{auth.name || auth.email}</span>
          <span className={`role-badge role-${auth.role.toLowerCase()}`}>{auth.role}</span>
          <button type="button" className="ghost-btn" onClick={handleLogout}>
            Sign Out
          </button>
        </div>
      </header>

      <main className="workspace">
        {tab === "chat" ? (
          <>
            <ChatPanel
              userRole={auth.role}
              messages={messages}
              setMessages={setMessages}
              selectedChunkId={selectedCitation?.chunkId || null}
              onSelectCitation={setSelectedCitation}
            />
            <CitationDrawer
              citation={selectedCitation}
              onClose={() => setSelectedCitation(null)}
            />
          </>
        ) : (
          <DocsPanel userRole={auth.role} />
        )}
      </main>
    </div>
  );
}
