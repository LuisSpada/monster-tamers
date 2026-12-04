let currentAccessToken: string | null = null;

export const AUTH_SESSION_CHANGED_EVENT =
  "monster-tamers-auth-changed";

function notifyAuthSessionChanged(): void {
  window.dispatchEvent(
    new Event(AUTH_SESSION_CHANGED_EVENT),
  );
}

export function getAccessToken(): string | null {
  return currentAccessToken;
}

export function setAccessToken(
  accessToken: string,
): void {
  currentAccessToken = accessToken;
  notifyAuthSessionChanged();
}

export function clearAccessToken(): void {
  currentAccessToken = null;
  notifyAuthSessionChanged();
}