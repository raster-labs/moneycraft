import { RuntimeConfigService } from '../http/runtime-config.service';

export const MC_NATIVE_AUTHORIZE_SESSION_KEY = 'mc.pendingNativeAuthorize.v1';

let inMemoryPendingNativeAuthorize: string | null = null;

/**
 * Matches `/api/v1/auth/native/authorize` at root OR under a non-root Jakarta EE WAR
 * Servlet context path (e.g. `/moneycraft/api/v1/auth/native/authorize?client_id=...`).
 * Strictly rejects external origins, protocol-relative URLs (`//`), backslashes,
 * path traversal (`..`), and ASCII control characters.
 */
const SAFE_NATIVE_AUTHORIZE_PATH_PATTERN =
  /^(\/[A-Za-z0-9._-]+)*\/api\/v1\/auth\/native\/authorize(?:\?[^\r\n]*)?$/;

function splitPathAndQuery(pathWithQuery: string): { path: string; query: string } {
  const qIdx = pathWithQuery.indexOf('?');
  if (qIdx < 0) {
    return { path: pathWithQuery, query: '' };
  }
  return {
    path: pathWithQuery.slice(0, qIdx),
    query: pathWithQuery.slice(qIdx),
  };
}

/**
 * Validates a `nativeAuthorize` query/session target against same-origin relative paths
 * and configured `RuntimeConfigService` API base path (supporting root `/` and non-root
 * `/moneycraft` deployments). Returns `null` if invalid or unsafe (open-redirect defense).
 */
function hasControlCharacter(value: string): boolean {
  for (let i = 0; i < value.length; i += 1) {
    const code = value.charCodeAt(i);
    if (code <= 0x1f || code === 0x7f) {
      return true;
    }
  }
  return false;
}

export function validateNativeAuthorizeTarget(
  raw: string | null | undefined,
  runtimeConfig: RuntimeConfigService,
): string | null {
  const candidate = (raw ?? '').trim();
  if (!candidate) {
    return null;
  }
  if (
    candidate.startsWith('//') ||
    candidate.includes('\\') ||
    candidate.includes('..') ||
    hasControlCharacter(candidate) ||
    /^[a-zA-Z][a-zA-Z0-9+.-]*:/.test(candidate)
  ) {
    return null;
  }

  const configuredBase = runtimeConfig.apiBaseUrl.replace(/\/+$/, '');
  const { path, query } = splitPathAndQuery(candidate);

  // Determine allowed relative base path (e.g., `/api/v1` or `/moneycraft/api/v1`)
  let configuredRelativeBasePath: string;
  if (configuredBase.startsWith('/')) {
    configuredRelativeBasePath = configuredBase;
  } else {
    try {
      configuredRelativeBasePath = new URL(configuredBase).pathname.replace(/\/+$/, '') || '/api/v1';
    } catch {
      configuredRelativeBasePath = '/api/v1';
    }
  }

  const expectedConfiguredPath = `${configuredRelativeBasePath}/auth/native/authorize`;
  const matchesConfigured = path === expectedConfiguredPath;
  const matchesStandardContextPath = SAFE_NATIVE_AUTHORIZE_PATH_PATTERN.test(candidate);

  if (!matchesConfigured && !matchesStandardContextPath) {
    return null;
  }

  if (runtimeConfig.hasCustomEndpointOverride()) {
    return runtimeConfig.url(`/auth/native/authorize${query}`);
  }

  return candidate;
}

export function persistPendingNativeAuthorize(validatedPath: string): void {
  inMemoryPendingNativeAuthorize = validatedPath;
  try {
    if (typeof sessionStorage !== 'undefined') {
      sessionStorage.setItem(MC_NATIVE_AUTHORIZE_SESSION_KEY, validatedPath);
    }
  } catch {
    // In-memory fallback already captured
  }
}

export function readPendingNativeAuthorize(): string | null {
  try {
    if (typeof sessionStorage !== 'undefined') {
      const stored = sessionStorage.getItem(MC_NATIVE_AUTHORIZE_SESSION_KEY);
      if (stored && stored.trim().length > 0) {
        return stored.trim();
      }
    }
  } catch {
    // Ignore storage read restrictions
  }
  return inMemoryPendingNativeAuthorize;
}

export function clearPendingNativeAuthorize(): void {
  inMemoryPendingNativeAuthorize = null;
  try {
    if (typeof sessionStorage !== 'undefined') {
      sessionStorage.removeItem(MC_NATIVE_AUTHORIZE_SESSION_KEY);
    }
  } catch {
    // Ignore storage remove restrictions
  }
}

export function consumePendingNativeAuthorize(): string | null {
  const val = readPendingNativeAuthorize();
  clearPendingNativeAuthorize();
  return val;
}
