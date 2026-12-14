import type { Services } from "./contracts";
import { createHttpServices } from "./httpServices";
import type { MockOptions } from "./mock/mockServices";

/**
 * Every operation is now backed by the real Gateway, including the player progress, which the
 * Player Service composes from the persisted monster and encounter data.
 *
 * The name and the second parameter are kept so existing call sites and tests keep working;
 * mock options only matter for the pure mock mode (see createServices).
 */
export function createHybridServices(
  baseUrl: string,
  mockOptions: MockOptions = {},
): Services {
  void mockOptions;

  return createHttpServices(baseUrl);
}
