/**
 * Central API configuration.
 *
 * VITE_API_MODE
 *   "mock" uses mock implementations for every service.
 *   "http" uses the backend for every operation.
 *
 * VITE_GATEWAY_BASE_URL
 *   Base URL of the API Gateway.
 *
 * VITE_MOCK_LATENCY_MS
 *   Simulated latency of the mock services (mock mode only).
 */
export type ApiMode = "mock" | "http";

function readMode(value: unknown): ApiMode {
  return value === "http" ? "http" : "mock";
}

export const apiConfig = {
  mode: readMode(import.meta.env.VITE_API_MODE),

  gatewayBaseUrl: String(
    import.meta.env.VITE_GATEWAY_BASE_URL ??
      "https://localhost:8080",
  ),

  mockLatencyMs: Number(
    import.meta.env.VITE_MOCK_LATENCY_MS ?? 350,
  ),
};