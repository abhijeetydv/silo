import axios from "axios";

const AUTH_STORAGE_KEY = "silo_auth";

let onUnauthorizedHandler = null;
let handlingUnauthorized = false;

export function setUnauthorizedHandler(handler) {
  onUnauthorizedHandler = handler;
}

export function getStoredAuth() {
  try {
    const raw = localStorage.getItem(AUTH_STORAGE_KEY);
    return raw ? JSON.parse(raw) : null;
  } catch {
    return null;
  }
}

export function setStoredAuth(auth) {
  if (auth) {
    handlingUnauthorized = false;
    localStorage.setItem(AUTH_STORAGE_KEY, JSON.stringify(auth));
  } else {
    localStorage.removeItem(AUTH_STORAGE_KEY);
  }
}

const API_BASE_URL = import.meta.env.VITE_API_URL || "http://localhost:8080";

function triggerUnauthorized() {
  if (!handlingUnauthorized) {
    handlingUnauthorized = true;
    setStoredAuth(null);
    if (onUnauthorizedHandler) {
      onUnauthorizedHandler();
    }
  }
}

const api = axios.create({
  baseURL: API_BASE_URL,
});

api.interceptors.request.use((config) => {
  const auth = getStoredAuth();
  if (auth?.token) {
    config.headers.Authorization = `Bearer ${auth.token}`;
  }
  return config;
});

api.interceptors.response.use(
  (response) => response,
  (error) => {
    const status = error.response?.status;
    const url = error.config?.url || "";
    const isLoginEndpoint = url.includes("/api/auth/login");
    const isChangePasswordEndpoint = url.includes("/api/auth/change-password");
    const data = error.response?.data;
    const hasJsonErrorBody =
      Boolean(data) &&
      typeof data === "object" &&
      (data.status === 401 || Boolean(data.message) || Boolean(data.error));

    if (status === 401 && !isLoginEndpoint) {
      if (!(isChangePasswordEndpoint && hasJsonErrorBody)) {
        triggerUnauthorized();
      }
    }
    return Promise.reject(error);
  }
);

export function extractApiError(err, fallback = "Request failed.") {
  const data = err?.response?.data;
  if (typeof data === "string" && data.trim()) {
    return data.trim();
  }
  if (data && typeof data === "object") {
    if (typeof data.message === "string" && data.message.trim()) {
      return data.message.trim();
    }
    if (typeof data.error === "string" && data.error.trim()) {
      return data.error.trim();
    }
  }
  if (typeof err?.message === "string" && err.message.trim()) {
    return err.message.trim();
  }
  return fallback;
}

export async function changePassword(currentPassword, newPassword) {
  const { data } = await api.post("/api/auth/change-password", {
    currentPassword,
    newPassword,
  });
  return data;
}

export async function fetchConversations() {
  const { data } = await api.get("/api/conversations");
  return data;
}

export async function fetchConversation(conversationId) {
  const { data } = await api.get(`/api/conversations/${conversationId}`);
  return data;
}

export async function fetchAdminUsers() {
  const { data } = await api.get("/api/admin/users");
  return data;
}

export async function createAdminUser({ name, email, role }) {
  const { data } = await api.post("/api/admin/users", { name, email, role });
  return data;
}

export async function getAdminUser(userId) {
  const { data } = await api.get(`/api/admin/users/${userId}`);
  return data;
}

export async function updateAdminUserRole(userId, role) {
  const { data } = await api.patch(`/api/admin/users/${userId}/role`, { role });
  return data;
}

export async function resetAdminUserPassword(userId) {
  const { data } = await api.post(`/api/admin/users/${userId}/reset-password`);
  return data;
}

export async function updateAdminUserStatus(userId, active) {
  const { data } = await api.patch(`/api/admin/users/${userId}/status`, { active });
  return data;
}

export async function deleteAdminUser(userId) {
  await api.delete(`/api/admin/users/${userId}`);
}

export async function fetchAdminRoles() {
  const { data } = await api.get("/api/admin/roles");
  return data;
}

export async function createAdminRole({ name, displayName, isAdmin }) {
  const { data } = await api.post("/api/admin/roles", { name, displayName, isAdmin });
  return data;
}

export async function updateAdminRole(roleId, { displayName, active }) {
  const { data } = await api.patch(`/api/admin/roles/${roleId}`, { displayName, active });
  return data;
}

export async function deleteAdminRole(roleId) {
  await api.delete(`/api/admin/roles/${roleId}`);
}

export async function fetchRoleHierarchyEdges() {
  const { data } = await api.get("/api/admin/roles/edges");
  return data;
}

export async function addRoleHierarchyEdge(parentRoleId, childRoleId) {
  const { data } = await api.post("/api/admin/roles/edges", { parentRoleId, childRoleId });
  return data;
}

export async function removeRoleHierarchyEdge(parentRoleId, childRoleId) {
  await api.delete("/api/admin/roles/edges", {
    params: { parentRoleId, childRoleId },
  });
}

export async function streamChat(
  question,
  { conversationId = null, history = [], onToken, onDone, onError, signal } = {}
) {
  const auth = getStoredAuth();
  const payload = { question, history };
  if (conversationId) {
    payload.conversationId = conversationId;
  }
  const response = await fetch(`${API_BASE_URL}/api/chat/stream`, {
    method: "POST",
    headers: {
      "Content-Type": "application/json",
      ...(auth?.token ? { Authorization: `Bearer ${auth.token}` } : {}),
    },
    body: JSON.stringify(payload),
    signal,
  });

  if (response.status === 401) {
    triggerUnauthorized();
    throw new Error("Session expired. Please sign in again.");
  }

  if (!response.ok || !response.body) {
    let message = "Failed to query Silo.";
    try {
      const errBody = await response.json();
      if (errBody?.message) {
        message = errBody.message;
      }
    } catch {
      // Keep fallback message.
    }
    throw new Error(message);
  }

  const reader = response.body.getReader();
  const decoder = new TextDecoder("utf-8");
  let buffer = "";
  let receivedTerminalEvent = false;

  const processFrame = (rawFrame) => {
    const lines = rawFrame.split("\n");
    let eventName = "message";
    const dataLines = [];

    for (const line of lines) {
      if (line.startsWith("event:")) {
        eventName = line.slice(6).trim();
      } else if (line.startsWith("data:")) {
        dataLines.push(line.slice(5).trimStart());
      }
    }

    if (dataLines.length === 0) {
      return;
    }

    const payload = JSON.parse(dataLines.join("\n"));
    if (eventName === "token") {
      onToken?.(payload.text || "");
    } else if (eventName === "done") {
      receivedTerminalEvent = true;
      onDone?.(payload);
    } else if (eventName === "error") {
      receivedTerminalEvent = true;
      onError?.(payload.message || "Failed to generate response.");
    }
  };

  while (true) {
    const { done, value } = await reader.read();
    if (done) {
      buffer = (buffer + decoder.decode()).replace(/\r\n/g, "\n");
      break;
    }
    buffer = (buffer + decoder.decode(value, { stream: true })).replace(/\r\n/g, "\n");
    let boundaryIdx = buffer.indexOf("\n\n");
    while (boundaryIdx !== -1) {
      const frame = buffer.slice(0, boundaryIdx);
      buffer = buffer.slice(boundaryIdx + 2);
      if (frame.trim()) {
        processFrame(frame);
      }
      boundaryIdx = buffer.indexOf("\n\n");
    }
  }

  if (buffer.trim()) {
    processFrame(buffer);
  }

  if (!receivedTerminalEvent) {
    throw new Error("Stream ended unexpectedly.");
  }
}

export default api;
