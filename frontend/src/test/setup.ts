import "@testing-library/jest-dom/vitest";
import { afterEach } from "vitest";
import { clearAccessToken } from "@/api/authSession";

afterEach(() => {
  clearAccessToken();
});