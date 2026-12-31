import { AuthContext } from './useAuth';
import { useQueryClient } from '@tanstack/react-query';
import React, { useState } from 'react';
import type { ReactNode } from 'react';
import { authAPI } from '../api/auth';
import type { AuthResponse } from '../api/auth';

export const AuthProvider: React.FC<{ children: ReactNode }> = ({ children }) => {
  const queryClient = useQueryClient();
  const [user, setUser] = useState<AuthResponse | null>(() => {
    const token = localStorage.getItem('token');
    const userId = localStorage.getItem('userId');
    const username = localStorage.getItem('username');
    const email = localStorage.getItem('email');
    const name = localStorage.getItem('name');
    if (!token || !userId) return null;
    return { token, userId: Number(userId), username: username || '', email: email || '', name: name || '' };
  });
  const isAuthenticated = user !== null;

  const login = async (username: string, password: string) => {
    const response = await authAPI.login({ username, password });
    setUser(response);
    // localStorage는 authAPI.login에서 이미 처리됨
  };

  const register = async (username: string, email: string, password: string, nickname: string) => {
    const response = await authAPI.register({ username, email, password, nickname });
    setUser(response);
    // localStorage는 authAPI.register에서 이미 처리됨
  };

  const logout = () => {
    queryClient.clear();
    authAPI.logout();
    setUser(null);
  };

  return (
    <AuthContext.Provider value={{ isAuthenticated, user, login, register, logout }}>
      {children}
    </AuthContext.Provider>
  );
};
