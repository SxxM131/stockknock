import axios from 'axios';

// 프론트엔드는 FastAPI를 직접 호출하지 않는다.
// 모든 브라우저 요청은 Spring Boot(apiClient)만 사용한다.
// 이 파일은 하위 호환을 위해 남겨 두었으며, 새 코드에서 import 하지 않는다.
const FASTAPI_BASE_URL = 'http://localhost:8000';

export const fastApiClient = axios.create({
  baseURL: FASTAPI_BASE_URL,
  headers: {
    'Content-Type': 'application/json',
  },
});

// Request interceptor to add auth token (if needed)
fastApiClient.interceptors.request.use(
  (config) => {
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
fastApiClient.interceptors.response.use(
  (response) => response,
  (error) => {
    if (error.response?.status === 401) {
      localStorage.removeItem('token');
      window.location.href = '/login';
    }
    return Promise.reject(error);
  }
);
