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

function resolveApiBaseUrl() {
  const configured = import.meta.env.VITE_API_URL?.trim();
  if (configured) {
    return configured.replace(/\/+$/, "");
  }
  if (import.meta.env.DEV) {
    return "http://localhost:8080";
  }
  return "";
}

const API_BASE_URL = resolveApiBaseUrl();
const MISSING_API_URL_ERROR = "Backend API URL is not configured (VITE_API_URL).";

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
  baseURL: API_BASE_URL || undefined,
});

api.interceptors.request.use((config) => {
  if (!API_BASE_URL) {
    return Promise.reject(new Error(MISSING_API_URL_ERROR));
  }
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

function isHtmlResponse(text) {
  return /<(?:!doctype|html|head|body)\b/i.test(text);
}

function formatRateLimitMessage(retryAfterRaw, serverMessage) {
  const seconds = Number.parseInt(String(retryAfterRaw || "").trim(), 10);
  if (Number.isFinite(seconds) && seconds > 0) {
    return `Too many requests. Please wait ${seconds}s and try again.`;
  }
  return serverMessage || "Too many requests. Please wait a moment and try again.";
}

function fallbackForStatus(status, retryAfter, fallback) {
  if (status === 400) return "Invalid request.";
  if (status === 403) return "Access denied.";
  if (status === 409) return "Request conflicts with existing data.";
  if (status === 429) return formatRateLimitMessage(retryAfter);
  if (status === 502 || status === 503 || status === 504) {
    return "Service is temporarily unavailable. Please try again in a moment.";
  }
  return fallback;
}

export function extractApiError(err, fallback = "Request failed.") {
  if (!err?.response) {
    if (err?.message === MISSING_API_URL_ERROR) {
      return MISSING_API_URL_ERROR;
    }
    if (err?.code === "ERR_NETWORK" || err?.message === "Network Error") {
      return "Unable to reach the server. It may be starting up—please wait a moment and try again.";
    }
    if (typeof err?.message === "string" && err.message.trim()) {
      return err.message.trim();
    }
    return fallback;
  }

  const status = err.response.status;
  const retryAfter = err.response.headers?.["retry-after"];
  const data = err.response.data;

  if (status === 429) {
    const serverMsg = data && typeof data === "object" && typeof data.message === "string"
      ? data.message.trim()
      : "";
    return formatRateLimitMessage(retryAfter, serverMsg);
  }

  if (typeof data === "string" && data.trim() && !isHtmlResponse(data)) {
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
  return fallbackForStatus(status, retryAfter, fallback);
}

export async function checkBackendHealth(signal) {
  if (!API_BASE_URL) {
    throw new Error(MISSING_API_URL_ERROR);
  }
  const response = await fetch(`${API_BASE_URL}/actuator/health`, {
    method: "GET",
    signal,
  });
  if (!response.ok) {
    throw new Error(`Health check returned ${response.status}`);
  }
  const data = await response.json();
  if (data?.status !== "UP") {
    throw new Error("Backend health is not UP");
  }
  return data;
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
  if (!API_BASE_URL) {
    throw new Error(MISSING_API_URL_ERROR);
  }
  const auth = getStoredAuth();
  const payload = { question, history };
  if (conversationId) {
    payload.conversationId = conversationId;
  }
  let response;
  try {
    response = await fetch(`${API_BASE_URL}/api/chat/stream`, {
      method: "POST",
      headers: {
        "Content-Type": "application/json",
        ...(auth?.token ? { Authorization: `Bearer ${auth.token}` } : {}),
      },
      body: JSON.stringify(payload),
      signal,
    });
  } catch (err) {
    if (err?.name === "AbortError") {
      throw err;
    }
    throw new Error("Unable to reach the server. It may be starting up—please wait a moment and try again.");
  }

  if (response.status === 401) {
    triggerUnauthorized();
    throw new Error("Session expired. Please sign in again.");
  }

  if (!response.ok || !response.body) {
    const retryAfter = response.headers.get("Retry-After");
    let serverMessage = "";
    try {
      const text = await response.text();
      if (text && !isHtmlResponse(text)) {
        try {
          const errBody = JSON.parse(text);
          if (typeof errBody?.message === "string") {
            serverMessage = errBody.message.trim();
          }
        } catch {
          serverMessage = text.trim();
        }
      }
    } catch {
      // Ignore body read error and fall back by status.
    }

    if (response.status === 429) {
      throw new Error(formatRateLimitMessage(retryAfter, serverMessage));
    }
    throw new Error(serverMessage || fallbackForStatus(response.status, retryAfter, "Failed to query Silo."));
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
