/**
 * NEXORA API Client
 * مطابق با قرارداد /v1 که در ریپازیتوری اصلی تعریف شده
 */

class NexoraAPI {
  constructor(config) {
    this.base = config.API_BASE.replace(/\/$/, "");
    this.version = config.API_VERSION || "v1";
    this.token = localStorage.getItem("nexora_session") || null;
  }

  setToken(token) {
    this.token = token;
    if (token) {
      localStorage.setItem("nexora_session", token);
    } else {
      localStorage.removeItem("nexora_session");
    }
  }

  async request(path, options = {}) {
    const url = `${this.base}/${this.version}${path}`;
    const headers = {
      "Content-Type": "application/json",
      ...(this.token ? { Authorization: `Bearer ${this.token}` } : {}),
      ...options.headers,
    };

    const res = await fetch(url, { ...options, headers });
    const data = await res.json().catch(() => ({}));

    if (!res.ok) {
      const msg = data.error || data.message || `HTTP ${res.status}`;
      throw new Error(msg);
    }
    return data;
  }

  async loginWithGoogle(idToken, nonce) {
    const data = await this.request("/auth/google", {
      method: "POST",
      body: JSON.stringify({ id_token: idToken, nonce }),
    });
    if (data.access_token || data.token || data.session_token) {
      this.setToken(data.access_token || data.token || data.session_token);
    }
    return data;
  }

  async me() {
    return this.request("/auth/me");
  }

  async logout() {
    try {
      await this.request("/auth/logout", { method: "POST" });
    } finally {
      this.setToken(null);
    }
  }

  async getProfile() {
    return this.request("/profile");
  }

  async updateProfile(payload) {
    return this.request("/profile", {
      method: "PUT",
      body: JSON.stringify(payload),
    });
  }

  async searchUsers(email) {
    return this.request(`/users/search?q=${encodeURIComponent(email)}`);
  }

  async getSavedMessages() {
    return this.request("/saved-messages");
  }

  async createSavedMessage(title, content) {
    return this.request("/saved-messages", { method: "POST", body: JSON.stringify({ title, content }) });
  }

  async deleteSavedMessage(id) {
    return this.request(`/saved-messages/${encodeURIComponent(id)}`, { method: "DELETE" });
  }

  async getConversations() {
    return this.request("/conversations");
  }

  async createConversation(payload) {
    return this.request("/conversations", {
      method: "POST",
      body: JSON.stringify(payload),
    });
  }

  async getMessages(conversationId) {
    return this.request(`/conversations/${conversationId}/messages`);
  }

  async sendMessage(conversationId, content, extra = {}) {
    return this.request(`/conversations/${conversationId}/messages`, {
      method: "POST",
      body: JSON.stringify({
        content,
        ...extra,
      }),
    });
  }

  async health() {
    const url = `${this.base}/health`;
    const res = await fetch(url);
    return res.json();
  }
}

const api = new NexoraAPI(NEXORA_CONFIG);
