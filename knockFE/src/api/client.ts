import { waitForBackend } from './readiness';
import axios from 'axios';

const API_BASE_URL = import.meta.env.VITE_API_BASE_URL || '/api';

export const apiClient = axios.create({
  baseURL: API_BASE_URL,
  headers: {
    'Content-Type': 'application/json',
  },
});

// Request interceptor to add auth token
apiClient.interceptors.request.use(
  async (config) => {
    if (['/auth/register', '/auth/login', '/ai/chat'].includes(config.url ?? '')) {
      await waitForBackend();
    }
    const token = localStorage.getItem('token');
    if (token) {
      config.headers.Authorization = `Bearer ${token}`;
    }
    return config;
  },
  (error) => {
    return Promise.reject(error);
  }
);

// Response interceptor for error handling
apiClient.interceptors.response.use(
  (response) => response,
  (error) => {
    if (error.response?.status === 401 && window.location.pathname !== '/login') {
      for (const key of ['token', 'userId', 'username', 'email', 'name']) {
        localStorage.removeItem(key);
      }
      window.location.replace('/login');
    }
    return Promise.reject(error);
  }
);
