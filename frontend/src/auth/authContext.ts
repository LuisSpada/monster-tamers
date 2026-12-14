import { createContext } from "react";

export interface AuthContextValue {
  isAuthenticated: boolean;
  isInitializing: boolean;
  signIn(accessToken: string): void;
  logout(): Promise<void>;
}

export const AuthContext =
  createContext<AuthContextValue | null>(null);