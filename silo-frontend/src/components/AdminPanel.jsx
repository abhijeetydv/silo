import { useState } from "react";
import AdminRolesPanel from "./AdminRolesPanel";
import AdminUsersPanel from "./AdminUsersPanel";

const ADMIN_TABS = [
  { id: "users", label: "User Management" },
  { id: "roles", label: "Roles & Access Management" },
];

export default function AdminPanel({ currentUserEmail }) {
  const [activeTab, setActiveTab] = useState("users");

  return (
    <div className="admin-panel-shell">
      <div className="admin-subtabs" role="tablist" aria-label="Admin sections">
        {ADMIN_TABS.map((item) => {
          const isSelected = activeTab === item.id;
          return (
            <button
              key={item.id}
              type="button"
              role="tab"
              id={`admin-tab-${item.id}`}
              aria-selected={isSelected}
              aria-controls={`admin-tabpanel-${item.id}`}
              className={`admin-subtab ${isSelected ? "active" : ""}`}
              onClick={() => setActiveTab(item.id)}
            >
              {item.label}
            </button>
          );
        })}
      </div>

      <div
        role="tabpanel"
        id={`admin-tabpanel-${activeTab}`}
        aria-labelledby={`admin-tab-${activeTab}`}
      >
        {activeTab === "users" ? (
          <AdminUsersPanel currentUserEmail={currentUserEmail} />
        ) : (
          <AdminRolesPanel />
        )}
      </div>
    </div>
  );
}
