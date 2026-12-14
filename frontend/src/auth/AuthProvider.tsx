import {
  useCallback,
  useEffect,
  useMemo,
  useState,
  type ReactNode,
} from "react";
import {
  logoutSession,
  refreshSession,
} from "@/api/auth";
import {
  AUTH_SESSION_CHANGED_EVENT,
  clearAccessToken,
  getAccessToken,
  setAccessToken,
} from "@/api/authSession";
import {
  AuthContext,
  type AuthContextValue,
} from "./authContext";

export function AuthProvider({
  children,
}: {
  children: ReactNode;
}) {
  const [isAuthenticated, setIsAuthenticated] =
    useState(() => Boolean(getAccessToken()));

  const [isInitializing, setIsInitializing] =
    useState(() => !getAccessToken());

  useEffect(() => {
    function refreshAuthenticationState() {
      setIsAuthenticated(Boolean(getAccessToken()));
    }

    window.addEventListener(
      AUTH_SESSION_CHANGED_EVENT,
      refreshAuthenticationState,
    );

    return () => {
      window.removeEventListener(
        AUTH_SESSION_CHANGED_EVENT,
        refreshAuthenticationState,
      );
    };
  }, []);

  useEffect(() => {
    if (getAccessToken()) {
      setIsInitializing(false);
      return;
    }

    let cancelled = false;

    void refreshSession().finally(() => {
      if (!cancelled) {
        setIsAuthenticated(Boolean(getAccessToken()));
        setIsInitializing(false);
      }
    });

    return () => {
      cancelled = true;
    };
  }, []);

  const signIn = useCallback(
    (accessToken: string) => {
      setAccessToken(accessToken);
      setIsInitializing(false);
    },
    [],
  );

  const logout = useCallback(async () => {
    try {
      await logoutSession();
    } catch {
      // Clear local session even if the server request fails.
    } finally {
      clearAccessToken();
    }
  }, []);

  const value = useMemo<AuthContextValue>(
    () => ({
      isAuthenticated,
      isInitializing,
      signIn,
      logout,
    }),
    [
      isAuthenticated,
      isInitializing,
      signIn,
      logout,
    ],
  );

  return (
    <AuthContext.Provider value={value}>
      {children}
    </AuthContext.Provider>
  );
}