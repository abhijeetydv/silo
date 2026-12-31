import { useCallback, useEffect, useState } from "react";
import {
  fetchConversation,
  fetchConversations,
  getStoredAuth,
  setStoredAuth,
  setUnauthorizedHandler,
} from "./api/client";
import AdminPanel from "./components/AdminPanel";
import AuthForm from "./components/AuthForm";
import ChangePasswordForm from "./components/ChangePasswordForm";
import ChatPanel from "./components/ChatPanel";
import CitationDrawer from "./components/CitationDrawer";
import DocsPanel from "./components/DocsPanel";
import HomePage from "./components/HomePage";
import SiloLogo from "./components/SiloLogo";

const NAV_ITEMS = [
  { id: "chat", label: "Ask Silo", subtitle: "Query authorized engineering docs, APIs, and runbooks" },
  { id: "docs", label: "Knowledge Base", subtitle: "Browse and manage role-isolated documentation" },
  { id: "admin", label: "Admin", subtitle: "Role management & access governance", adminOnly: true },
];

function NavIcon({ id }) {
  if (id === "chat") {
    return (
      <svg
        width="18"
        height="18"
        viewBox="0 0 24 24"
        fill="none"
        stroke="currentColor"
        strokeWidth="1.75"
        strokeLinecap="round"
        strokeLinejoin="round"
        aria-hidden="true"
      >
        <path d="M21 15a2 2 0 0 1-2 2H7l-4 4V5a2 2 0 0 1 2-2h14a2 2 0 0 1 2 2z" />
      </svg>
    );
  }
  if (id === "docs") {
    return (
      <svg
        width="18"
        height="18"
        viewBox="0 0 24 24"
        fill="none"
        stroke="currentColor"
        strokeWidth="1.75"
        strokeLinecap="round"
        strokeLinejoin="round"
        aria-hidden="true"
      >
        <path d="M12 5a3 3 0 1 0-5.997.125 4 4 0 0 0-2.526 5.77 4 4 0 0 0 .556 6.588A4 4 0 1 0 12 18Z" />
        <path d="M12 5a3 3 0 1 1 5.997.125 4 4 0 0 1 2.526 5.77 4 4 0 0 1-.556 6.588A4 4 0 1 1 12 18Z" />
        <path d="M15 13a4.5 4.5 0 0 1-3-4 4.5 4.5 0 0 1-3 4" />
        <path d="M17.599 6.5a3 3 0 0 0 .399-1.375" />
        <path d="M6.003 5.125A3 3 0 0 0 6.401 6.5" />
        <path d="M3.477 10.896a4 4 0 0 1 .585-.396" />
        <path d="M19.938 10.5a4 4 0 0 1 .585.396" />
        <path d="M6 18a4 4 0 0 1-1.967-.516" />
        <path d="M19.967 17.484A4 4 0 0 1 18 18" />
      </svg>
    );
  }
  return (
    <svg
      width="18"
      height="18"
      viewBox="0 0 24 24"
      fill="none"
      stroke="currentColor"
      strokeWidth="1.75"
      strokeLinecap="round"
      strokeLinejoin="round"
      aria-hidden="true"
    >
      <path d="M20 13c0 5-3.5 7.5-7.66 8.95a1 1 0 0 1-.67-.01C7.5 20.5 4 18 4 13V6a1 1 0 0 1 1-1c2 0 4.5-1.2 6.24-2.72a1.17 1.17 0 0 1 1.52 0C14.51 3.81 17 5 19 5a1 1 0 0 1 1 1z" />
      <path d="m9 12 2 2 4-4" />
    </svg>
  );
}

export default function App() {
  const [auth, setAuth] = useState(() => getStoredAuth());
  const [publicView, setPublicView] = useState(() =>
    window.location.pathname === "/login" ? "login" : "home"
  );
  const [tab, setTab] = useState("chat");
  const [messages, setMessages] = useState([]);
  const [conversations, setConversations] = useState([]);
  const [loadingConversations, setLoadingConversations] = useState(false);
  const [conversationsError, setConversationsError] = useState("");
  const [activeConversationId, setActiveConversationId] = useState(null);
  const [selectedCitation, setSelectedCitation] = useState(null);
  const [sessionMessage, setSessionMessage] = useState("");
  const [sidebarCollapsed, setSidebarCollapsed] = useState(false);
  const [mobileNavOpen, setMobileNavOpen] = useState(false);

  const loadConversations = useCallback(async () => {
    setLoadingConversations(true);
    setConversationsError("");
    try {
      const data = await fetchConversations();
      setConversations(data);
    } catch (err) {
      setConversationsError(err.response?.data?.message || "Failed to load chats.");
    } finally {
      setLoadingConversations(false);
    }
  }, []);

  useEffect(() => {
    if (auth && !auth.mustChangePassword) {
      loadConversations();
    } else {
      setConversations([]);
      setActiveConversationId(null);
    }
  }, [auth, loadConversations]);

  useEffect(() => {
    const handlePopState = () => {
      setPublicView(window.location.pathname === "/login" ? "login" : "home");
    };
    window.addEventListener("popstate", handlePopState);
    return () => window.removeEventListener("popstate", handlePopState);
  }, []);

  useEffect(() => {
    setUnauthorizedHandler(() => {
      setAuth(null);
      setMessages([]);
      setConversations([]);
      setActiveConversationId(null);
      setSelectedCitation(null);
      setTab("chat");
      setMobileNavOpen(false);
      setPublicView("login");
      if (window.location.pathname !== "/login") {
        window.history.replaceState(null, "", "/login");
      }
      setSessionMessage("Session expired. Please sign in again.");
    });
    return () => setUnauthorizedHandler(null);
  }, []);

  function navigatePublic(view) {
    setPublicView(view);
    const targetPath = view === "login" ? "/login" : "/";
    if (window.location.pathname !== targetPath) {
      window.history.pushState(null, "", targetPath);
    }
  }

  function handleAuthSuccess(data) {
    setSessionMessage("");
    setStoredAuth(data);
    setAuth(data);
    if (window.location.pathname === "/login") {
      window.history.replaceState(null, "", "/");
    }
  }

  function handleLogout() {
    setSessionMessage("");
    setStoredAuth(null);
    setAuth(null);
    setMessages([]);
    setConversations([]);
    setActiveConversationId(null);
    setSelectedCitation(null);
    setTab("chat");
    setMobileNavOpen(false);
    setPublicView("home");
    if (window.location.pathname !== "/") {
      window.history.replaceState(null, "", "/");
    }
  }

  function handleNewChat() {
    setActiveConversationId(null);
    setMessages([]);
    setSelectedCitation(null);
    setTab("chat");
    setMobileNavOpen(false);
  }

  async function handleSelectConversation(id) {
    setTab("chat");
    setSelectedCitation(null);
    setMobileNavOpen(false);
    try {
      const detail = await fetchConversation(id);
      setActiveConversationId(detail.id);
      setMessages(
        (detail.messages || []).map((m) => ({
          id: m.id,
          sender: m.role === "user" ? "user" : "assistant",
          text: m.content,
          citations: m.citations || [],
          insufficientContext: Boolean(m.insufficientContext),
          status: m.status || null,
          streaming: false,
          error: false,
        }))
      );
    } catch (err) {
      setConversationsError(err.response?.data?.message || "Failed to load conversation.");
    }
  }

  function handleConversationUpdated(conversationId) {
    if (conversationId) {
      setActiveConversationId(conversationId);
    }
    loadConversations();
  }

  function handleSelectTab(nextTab) {
    if (nextTab === "chat") {
      handleNewChat();
      return;
    }
    setTab(nextTab);
    setSelectedCitation(null);
    setMobileNavOpen(false);
  }

  if (!auth) {
    if (publicView === "login" || sessionMessage) {
      return (
        <AuthForm
          onAuthSuccess={handleAuthSuccess}
          initialMessage={sessionMessage}
          onClearInitialMessage={() => setSessionMessage("")}
          onBackToHome={() => {
            setSessionMessage("");
            navigatePublic("home");
          }}
        />
      );
    }
    return <HomePage onNavigateToLogin={() => navigatePublic("login")} />;
  }

  if (auth.mustChangePassword === true) {
    return (
      <ChangePasswordForm
        userEmail={auth.email}
        onPasswordChanged={handleAuthSuccess}
        onSignOut={handleLogout}
      />
    );
  }

  const isAdmin = auth.role === "ADMIN";
  const visibleNav = NAV_ITEMS.filter((item) => !item.adminOnly || isAdmin);
  const activeNav = visibleNav.find((item) => item.id === tab) || visibleNav[0];
  const displayName = auth.name || auth.email;

  return (
    <div className={`app-shell ${sidebarCollapsed ? "sidebar-collapsed" : ""}`}>
      {mobileNavOpen && (
        <div
          className="mobile-nav-backdrop"
          onClick={() => setMobileNavOpen(false)}
          aria-hidden="true"
        />
      )}

      <aside
        className={`sidebar ${mobileNavOpen ? "mobile-open" : ""}`}
        aria-label="Primary navigation"
      >
        <div className="sidebar-top">
          <div className="sidebar-brand-row">
            <SiloLogo size={24} compact={sidebarCollapsed} />
            <button
              type="button"
              className="icon-btn desktop-only"
              onClick={() => setSidebarCollapsed((c) => !c)}
              aria-label={sidebarCollapsed ? "Expand sidebar" : "Collapse sidebar"}
              title={sidebarCollapsed ? "Expand sidebar" : "Collapse sidebar"}
            >
              {sidebarCollapsed ? "›" : "‹"}
            </button>
            <button
              type="button"
              className="icon-btn mobile-only"
              onClick={() => setMobileNavOpen(false)}
              aria-label="Close navigation menu"
            >
              ✕
            </button>
          </div>

          <nav className="sidebar-nav">
            {visibleNav.map((item) => {
              const isActive =
                item.id === "chat" ? tab === "chat" && !activeConversationId : tab === item.id;
              return (
                <button
                  key={item.id}
                  type="button"
                  className={`nav-item ${isActive ? "active" : ""}`}
                  aria-current={isActive ? "page" : undefined}
                  aria-label={item.label}
                  onClick={() => handleSelectTab(item.id)}
                  title={sidebarCollapsed ? item.label : undefined}
                >
                  <span className="nav-indicator" aria-hidden="true" />
                  <span className="nav-icon" aria-hidden="true">
                    <NavIcon id={item.id} />
                  </span>
                  {!sidebarCollapsed && <span className="nav-label">{item.label}</span>}
                </button>
              );
            })}
          </nav>

          {!sidebarCollapsed && (
            <div className="recent-chats-section">
              <div className="recent-chats-header">
                <span className="mono-meta muted">Recent Chats</span>
              </div>

              {loadingConversations && conversations.length === 0 ? (
                <p className="recent-chats-state muted">Loading chats...</p>
              ) : conversationsError ? (
                <div className="recent-chats-error">
                  <span>{conversationsError}</span>
                  <button type="button" className="ghost-btn" onClick={loadConversations}>
                    Retry
                  </button>
                </div>
              ) : conversations.length === 0 ? (
                <p className="recent-chats-state muted">No saved chats yet.</p>
              ) : (
                <ul className="recent-chats-list" aria-label="Recent chats">
                  {conversations.map((conv) => {
                    const isSelected = tab === "chat" && activeConversationId === conv.id;
                    return (
                      <li key={conv.id} className={`recent-chat-row ${isSelected ? "active" : ""}`}>
                        <button
                          type="button"
                          className="recent-chat-select"
                          onClick={() => handleSelectConversation(conv.id)}
                          title={conv.title}
                        >
                          {conv.title}
                        </button>
                      </li>
                    );
                  })}
                </ul>
              )}
            </div>
          )}
        </div>

        <div className="sidebar-footer">
          {!sidebarCollapsed && (
            <div className="user-card">
              <div className="user-identity">
                <span className="user-name">{displayName}</span>
                {auth.name && <span className="user-sub">{auth.email}</span>}
              </div>
              <span className={`role-badge role-${auth.role.toLowerCase()}`}>
                Role: {auth.role}
              </span>
            </div>
          )}
          {!sidebarCollapsed ? (
            <button
              type="button"
              className="ghost-btn signout-btn"
              onClick={handleLogout}
            >
              Sign Out
            </button>
          ) : (
            <button
              type="button"
              className="icon-btn signout-icon-btn"
              onClick={handleLogout}
              aria-label="Sign Out"
              title="Sign Out"
              data-tooltip="Sign Out"
            >
              <svg
                width="18"
                height="18"
                viewBox="0 0 24 24"
                fill="none"
                stroke="currentColor"
                strokeWidth="1.75"
                strokeLinecap="round"
                strokeLinejoin="round"
                aria-hidden="true"
              >
                <path d="M9 21H5a2 2 0 0 1-2-2V5a2 2 0 0 1 2-2h4" />
                <polyline points="16 17 21 12 16 7" />
                <line x1="21" x2="9" y1="12" y2="12" />
              </svg>
            </button>
          )}
        </div>
      </aside>

      <div className="main-column">
        <header className="workspace-header">
          <div className="header-left">
            <button
              type="button"
              className="icon-btn mobile-only"
              onClick={() => setMobileNavOpen(true)}
              aria-label="Open navigation menu"
            >
              ☰
            </button>
            <div className="header-title-group">
              <h1 className="page-title">{activeNav.label}</h1>
              <span className="page-subtitle">{activeNav.subtitle}</span>
            </div>
          </div>

          <div className="header-right">
            <span className="header-user">{displayName}</span>
            <span className={`role-badge role-${auth.role.toLowerCase()}`}>{auth.role}</span>
          </div>
        </header>

        <main className="workspace">
          {tab === "chat" ? (
            <div className="chat-layout">
              <ChatPanel
                userName={auth.name}
                userRole={auth.role}
                conversationId={activeConversationId}
                onConversationUpdated={handleConversationUpdated}
                messages={messages}
                setMessages={setMessages}
                selectedChunkId={selectedCitation?.chunkId || null}
                onSelectCitation={setSelectedCitation}
              />
              <CitationDrawer
                citation={selectedCitation}
                onClose={() => setSelectedCitation(null)}
              />
            </div>
          ) : tab === "docs" ? (
            <DocsPanel userRole={auth.role} />
          ) : (
            <AdminPanel currentUserEmail={auth.email} />
          )}
        </main>
      </div>
    </div>
  );
}
