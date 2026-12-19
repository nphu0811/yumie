// Core handler for Supabase Edge Function `delete-account`.
// Pure TypeScript (no URL-based imports) so it can be imported directly by
// both Deno (`index.ts`) and local HTTP integration tests on Node 24+.

export const ALLOWED_IMAGE_BUCKETS = new Set(["user-recipe-images", "recipe-images", "user-avatars"]);
const UUID_REGEX = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i;
const MAX_GOOGLE_ID_TOKEN_AGE_SECONDS = 600;

export const corsHeaders: Record<string, string> = {
  "Access-Control-Allow-Origin": "*",
  "Access-Control-Allow-Headers": "authorization, x-client-info, apikey, content-type",
  "Access-Control-Allow-Methods": "POST, OPTIONS",
};

export interface VerifiedBucketPath {
  bucket_id: string;
  object_name: string;
}

export interface StorageListEntry {
  name?: string | null;
  id?: string | null;
}

export interface StorageBucketApi {
  list(
    prefix: string,
    options: { limit: number; offset: number }
  ): Promise<{ data: StorageListEntry[] | null; error: { message?: string } | null }>;
  remove(paths: string[]): Promise<{ data?: unknown; error: { message?: string } | null }>;
}

export interface AuthUserIdentity {
  provider?: string;
  id?: string;
  identity_data?: Record<string, unknown>;
}

export interface AuthUserRecord {
  id: string;
  email?: string | null;
  app_metadata?: Record<string, unknown>;
  identities?: AuthUserIdentity[];
}

export interface CallerAuthClient {
  auth: {
    getUser(): Promise<{ data: { user: AuthUserRecord | null } | null; error: { message?: string } | null }>;
  };
}

export interface AnonAuthClient {
  auth: {
    signInWithPassword(creds: {
      email: string;
      password: string;
    }): Promise<{ data: { user: AuthUserRecord | null } | null; error: { message?: string } | null }>;
    signInWithIdToken(params: {
      provider: string;
      token: string;
      nonce: string;
    }): Promise<{ data: { user: AuthUserRecord | null } | null; error: { message?: string } | null }>;
  };
}

export interface AdminSupabaseClient {
  storage: {
    from(bucketId: string): StorageBucketApi;
  };
  rpc(
    fnName: string,
    params?: Record<string, unknown>
  ): Promise<{ data: unknown; error: { message?: string; code?: string } | null }>;
  auth: {
    admin: {
      getUserById?(
        userId: string
      ): Promise<{
        data?: { user: AuthUserRecord | null } | null;
        error?: { message?: string; status?: number } | null;
      }>;
      deleteUser(
        userId: string
      ): Promise<{ data?: unknown; error: { message?: string; status?: number } | null }>;
    };
  };
}

export interface DeleteAccountDependencies {
  getConfig(): {
    supabaseUrl: string;
    anonKey: string;
    serviceRoleKey: string;
    reconcileSecret?: string;
  };
  createCallerClient(url: string, anonKey: string, authHeader: string): CallerAuthClient;
  createAnonClient(url: string, anonKey: string): AnonAuthClient;
  createAdminClient(url: string, serviceRoleKey: string): AdminSupabaseClient;
  nowSeconds?(): number;
  logError?(message: string): void;
}

interface InternalDiagnosticError extends Error {
  publicStatus?: number;
  publicCode?: string;
  publicMessage?: string;
  internalCode: string;
}

function makeDiagnosticError(
  internalCode: string,
  internalMessage: string,
  options?: { publicStatus?: number; publicCode?: string; publicMessage?: string }
): InternalDiagnosticError {
  const err = new Error(internalMessage) as InternalDiagnosticError;
  err.internalCode = internalCode;
  if (options?.publicStatus !== undefined) err.publicStatus = options.publicStatus;
  if (options?.publicCode !== undefined) err.publicCode = options.publicCode;
  if (options?.publicMessage !== undefined) err.publicMessage = options.publicMessage;
  return err;
}

export function jsonResponse(status: number, payload: Record<string, unknown>): Response {
  return new Response(JSON.stringify(payload), {
    status,
    headers: { ...corsHeaders, "Content-Type": "application/json; charset=utf-8" },
  });
}

export function isStrictOwnedUserObjectPath(userId: string, bucketId: string, objectName: string): boolean {
  if (!userId || !UUID_REGEX.test(userId.trim())) return false;
  if (!ALLOWED_IMAGE_BUCKETS.has(bucketId)) return false;
  if (typeof objectName !== "string") return false;
  const clean = objectName.trim();
  if (!clean || clean.includes("..") || clean.includes("\\") || clean.startsWith("system/") || clean.includes("?") || clean.includes("#")) {
    return false;
  }
  const uidLower = userId.trim().toLowerCase();
  const strictRegex = new RegExp(
    `^users/${uidLower}/[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}\\.(jpg|png|webp)$`
  );
  return strictRegex.test(clean);
}

export function filterVerifiedUserPaths(
  userId: string,
  candidates: Array<{ bucket_id?: unknown; object_name?: unknown }>
): VerifiedBucketPath[] {
  const seen = new Set<string>();
  const out: VerifiedBucketPath[] = [];
  for (const item of candidates) {
    if (!item || typeof item !== "object") continue;
    const bucketId = typeof item.bucket_id === "string" ? item.bucket_id.trim() : "";
    const objectName = typeof item.object_name === "string" ? item.object_name.trim() : "";
    if (!isStrictOwnedUserObjectPath(userId, bucketId, objectName)) continue;
    const key = `${bucketId}:${objectName}`;
    if (!seen.has(key)) {
      seen.add(key);
      out.push({ bucket_id: bucketId, object_name: objectName });
    }
  }
  return out;
}

export async function listVerifiedUserBucketPaths(
  adminClient: AdminSupabaseClient,
  bucketId: string,
  userId: string
): Promise<string[]> {
  if (!ALLOWED_IMAGE_BUCKETS.has(bucketId) || !UUID_REGEX.test(userId.trim())) {
    throw makeDiagnosticError("INVALID_BUCKET_OR_UID", "Unsupported bucket or invalid userId");
  }
  const uidLower = userId.trim().toLowerCase();
  const prefix = `users/${uidLower}`;
  const collected: string[] = [];
  let offset = 0;
  const limit = 100;

  while (true) {
    const { data, error } = await adminClient.storage.from(bucketId).list(prefix, { limit, offset });
    if (error) {
      throw makeDiagnosticError("STORAGE_LIST_FAILED", `Storage list failed for ${bucketId}`);
    }
    if (!data || data.length === 0) {
      break;
    }
    for (const entry of data) {
      if (!entry || typeof entry.name !== "string") continue;
      const name = entry.name.trim();
      if (!name || name === ".emptyFolderPlaceholder" || entry.id === null) continue;
      if (name.includes("/") || name.includes("\\") || name.includes("..")) continue;
      const fullPath = `${prefix}/${name}`;
      if (isStrictOwnedUserObjectPath(uidLower, bucketId, fullPath)) {
        collected.push(fullPath);
      }
    }
    if (data.length < limit) {
      break;
    }
    offset += data.length;
  }
  return collected;
}

function decodeBase64UrlToUtf8(segment: string): string {
  const norm = segment.replace(/-/g, "+").replace(/_/g, "/");
  const pad = norm.length % 4 === 0 ? "" : "=".repeat(4 - (norm.length % 4));
  const binary = atob(norm + pad);
  const bytes = new Uint8Array(binary.length);
  for (let i = 0; i < binary.length; i++) {
    bytes[i] = binary.charCodeAt(i);
  }
  return new TextDecoder().decode(bytes);
}

async function sha256LowerHex(input: string): Promise<string> {
  const buf = await crypto.subtle.digest("SHA-256", new TextEncoder().encode(input));
  return Array.from(new Uint8Array(buf))
    .map((b) => b.toString(16).padStart(2, "0"))
    .join("");
}

function parseJwtPayload(jwtToken: string): Record<string, unknown> | null {
  const parts = jwtToken.trim().split(".");
  if (parts.length !== 3 || !parts[0] || !parts[1] || !parts[2]) {
    return null;
  }
  try {
    const jsonText = decodeBase64UrlToUtf8(parts[1]);
    const parsed = JSON.parse(jsonText);
    return parsed && typeof parsed === "object" ? (parsed as Record<string, unknown>) : null;
  } catch {
    return null;
  }
}

function doesGoogleTokenMatchCallerAccount(
  jwtUser: AuthUserRecord,
  googlePayload: Record<string, unknown>
): boolean {
  const googleSub = typeof googlePayload.sub === "string" ? googlePayload.sub.trim() : "";
  const googleEmail = typeof googlePayload.email === "string" ? googlePayload.email.trim().toLowerCase() : "";
  const googleEmailVerified = googlePayload.email_verified === true || googlePayload.email_verified === "true";

  const identities = Array.isArray(jwtUser.identities) ? jwtUser.identities : [];
  for (const ident of identities) {
    if (!ident || ident.provider !== "google") continue;
    const dataSub =
      typeof ident.identity_data?.sub === "string"
        ? ident.identity_data.sub.trim()
        : typeof ident.id === "string"
        ? ident.id.trim()
        : "";
    if (googleSub && dataSub && googleSub === dataSub) {
      return true;
    }
    const identEmail =
      typeof ident.identity_data?.email === "string" ? ident.identity_data.email.trim().toLowerCase() : "";
    if (googleEmail && googleEmailVerified && identEmail && googleEmail === identEmail) {
      return true;
    }
  }

  const callerEmail = typeof jwtUser.email === "string" ? jwtUser.email.trim().toLowerCase() : "";
  return Boolean(googleEmail && googleEmailVerified && callerEmail && googleEmail === callerEmail);
}

interface ReauthVerificationResult {
  provided: boolean;
  verified: boolean;
  failureResponse?: Response;
}

async function verifyReauthentication(
  reqBody: Record<string, unknown>,
  jwtUser: AuthUserRecord,
  anonClient: AnonAuthClient,
  nowSeconds: number
): Promise<ReauthVerificationResult> {
  const rawReauth = reqBody.reauth;
  if (rawReauth === undefined || rawReauth === null) {
    return { provided: false, verified: false };
  }
  if (typeof rawReauth !== "object" || Array.isArray(rawReauth)) {
    return {
      provided: true,
      verified: false,
      failureResponse: jsonResponse(400, {
        deleted: false,
        code: "INVALID_REAUTH_PAYLOAD",
        error: "Dữ liệu xác thực lại không đúng định dạng.",
      }),
    };
  }

  const reauthObj = rawReauth as Record<string, unknown>;
  const method = typeof reauthObj.method === "string" ? reauthObj.method.trim().toLowerCase() : "";
  const expectedUserId = jwtUser.id.trim().toLowerCase();

  if (method === "password") {
    const password = typeof reauthObj.password === "string" ? reauthObj.password : "";
    const email = typeof jwtUser.email === "string" ? jwtUser.email.trim() : "";
    if (!email) {
      return {
        provided: true,
        verified: false,
        failureResponse: jsonResponse(400, {
          deleted: false,
          code: "REAUTH_METHOD_UNAVAILABLE",
          error: "Tài khoản này chưa có email đăng nhập bằng mật khẩu; hãy xác thực lại bằng Google.",
        }),
      };
    }
    if (!password) {
      return {
        provided: true,
        verified: false,
        failureResponse: jsonResponse(403, {
          deleted: false,
          code: "REAUTH_REQUIRED",
          error: "Vui lòng nhập mật khẩu hiện tại để xác nhận xóa tài khoản.",
        }),
      };
    }

    const { data, error } = await anonClient.auth.signInWithPassword({ email, password });
    const reauthUid = data?.user?.id ? String(data.user.id).trim().toLowerCase() : "";
    if (error || !reauthUid) {
      return {
        provided: true,
        verified: false,
        failureResponse: jsonResponse(403, {
          deleted: false,
          code: "REAUTH_FAILED",
          error: "Mật khẩu xác nhận không chính xác.",
        }),
      };
    }
    if (reauthUid !== expectedUserId) {
      return {
        provided: true,
        verified: false,
        failureResponse: jsonResponse(403, {
          deleted: false,
          code: "REAUTH_MISMATCH",
          error: "Thông tin xác thực lại không khớp với tài khoản hiện tại.",
        }),
      };
    }
    return { provided: true, verified: true };
  }

  if (method === "google") {
    const idToken = typeof reauthObj.id_token === "string" ? reauthObj.id_token.trim() : "";
    const rawNonce = typeof reauthObj.nonce === "string" ? reauthObj.nonce.trim() : "";
    if (!idToken || !rawNonce) {
      return {
        provided: true,
        verified: false,
        failureResponse: jsonResponse(403, {
          deleted: false,
          code: "REAUTH_REQUIRED",
          error: "Vui lòng xác thực lại bằng Google trước khi xóa tài khoản.",
        }),
      };
    }

    const payload = parseJwtPayload(idToken);
    if (!payload) {
      return {
        provided: true,
        verified: false,
        failureResponse: jsonResponse(403, {
          deleted: false,
          code: "REAUTH_FAILED",
          error: "Google ID Token xác thực lại không hợp lệ.",
        }),
      };
    }

    const tokenNonce = typeof payload.nonce === "string" ? payload.nonce.trim().toLowerCase() : "";
    const expectedHashedNonce = await sha256LowerHex(rawNonce);
    if (!tokenNonce || (tokenNonce !== expectedHashedNonce && tokenNonce !== rawNonce.toLowerCase())) {
      return {
        provided: true,
        verified: false,
        failureResponse: jsonResponse(403, {
          deleted: false,
          code: "REAUTH_NONCE_MISMATCH",
          error: "Nonce xác thực Google không khớp. Vui lòng thử lại.",
        }),
      };
    }

    const iat = typeof payload.iat === "number" ? payload.iat : Number(payload.iat ?? 0);
    if (!Number.isFinite(iat) || iat <= 0 || nowSeconds - iat > MAX_GOOGLE_ID_TOKEN_AGE_SECONDS || iat - nowSeconds > 60) {
      return {
        provided: true,
        verified: false,
        failureResponse: jsonResponse(403, {
          deleted: false,
          code: "REAUTH_EXPIRED",
          error: "Phiên xác thực Google đã hết hạn. Vui lòng xác nhận lại tài khoản Google.",
        }),
      };
    }

    // Chặn trước khi gọi signInWithIdToken để không vô tình tạo user Google lạ nếu chọn sai tài khoản
    if (!doesGoogleTokenMatchCallerAccount(jwtUser, payload)) {
      return {
        provided: true,
        verified: false,
        failureResponse: jsonResponse(403, {
          deleted: false,
          code: "REAUTH_MISMATCH",
          error: "Tài khoản Google bạn vừa chọn không khớp với tài khoản Yumie đang đăng nhập.",
        }),
      };
    }

    const { data, error } = await anonClient.auth.signInWithIdToken({
      provider: "google",
      token: idToken,
      nonce: rawNonce,
    });
    const reauthUid = data?.user?.id ? String(data.user.id).trim().toLowerCase() : "";
    if (error || !reauthUid) {
      return {
        provided: true,
        verified: false,
        failureResponse: jsonResponse(403, {
          deleted: false,
          code: "REAUTH_FAILED",
          error: "Không thể xác minh chữ ký tài khoản Google. Vui lòng thử lại.",
        }),
      };
    }
    if (reauthUid !== expectedUserId) {
      return {
        provided: true,
        verified: false,
        failureResponse: jsonResponse(403, {
          deleted: false,
          code: "REAUTH_MISMATCH",
          error: "Tài khoản Google không khớp với tài khoản Yumie đang đăng nhập.",
        }),
      };
    }
    return { provided: true, verified: true };
  }

  return {
    provided: true,
    verified: false,
    failureResponse: jsonResponse(400, {
      deleted: false,
      code: "UNSUPPORTED_REAUTH_METHOD",
      error: "Phương thức xác thực lại không được hỗ trợ.",
    }),
  };
}

async function isEqualSecret(expected: string, candidate: string): Promise<boolean> {
  if (!expected || !candidate) {
    return false;
  }
  const encoder = new TextEncoder();
  const [hashA, hashB] = await Promise.all([
    crypto.subtle.digest("SHA-256", encoder.encode(expected)),
    crypto.subtle.digest("SHA-256", encoder.encode(candidate)),
  ]);
  const bytesA = new Uint8Array(hashA);
  const bytesB = new Uint8Array(hashB);
  let diff = 0;
  for (let i = 0; i < bytesA.length; i++) {
    diff |= bytesA[i] ^ bytesB[i];
  }
  return diff === 0;
}

function isNotFoundAuthError(error?: { message?: string; status?: number } | null): boolean {
  if (!error) return false;
  if (error.status === 404) return true;
  const msg = String(error.message ?? "").toLowerCase();
  return msg.includes("not found") || msg.includes("user from sub claim in jwt does not exist");
}

async function ensureAuthUserDeleted(
  adminClient: AdminSupabaseClient,
  userId: string
): Promise<{ ok: boolean; alreadyGone: boolean; code?: string }> {
  if (typeof adminClient.auth.admin.getUserById === "function") {
    const { data, error } = await adminClient.auth.admin.getUserById(userId);
    if (!error && !data?.user) {
      return { ok: true, alreadyGone: true };
    }
    if (error && isNotFoundAuthError(error)) {
      return { ok: true, alreadyGone: true };
    }
    if (error) {
      return { ok: false, alreadyGone: false, code: "AUTH_LOOKUP_FAILED" };
    }
  }

  const { error: deleteAuthErr } = await adminClient.auth.admin.deleteUser(userId);
  if (!deleteAuthErr) {
    return { ok: true, alreadyGone: false };
  }
  if (isNotFoundAuthError(deleteAuthErr)) {
    return { ok: true, alreadyGone: true };
  }
  return { ok: false, alreadyGone: false, code: "AUTH_DELETE_FAILED" };
}

async function cleanVerifiedUserStorage(
  adminClient: AdminSupabaseClient,
  userId: string,
  leaseToken: string,
  seedCandidates: VerifiedBucketPath[]
): Promise<{ removedPrivateCount: number; removedLegacyCount: number; removedAvatarCount: number }> {
  const candidateSet = new Map<string, VerifiedBucketPath>();
  const addCandidates = (items: VerifiedBucketPath[]) => {
    for (const item of items) {
      candidateSet.set(`${item.bucket_id}:${item.object_name}`, item);
    }
  };
  addCandidates(seedCandidates);

  const listedPrivate = await listVerifiedUserBucketPaths(adminClient, "user-recipe-images", userId);
  const listedLegacy = await listVerifiedUserBucketPaths(adminClient, "recipe-images", userId);
  const listedAvatars = await listVerifiedUserBucketPaths(adminClient, "user-avatars", userId);
  addCandidates(
    filterVerifiedUserPaths(userId, [
      ...listedPrivate.map((p) => ({ bucket_id: "user-recipe-images", object_name: p })),
      ...listedLegacy.map((p) => ({ bucket_id: "recipe-images", object_name: p })),
      ...listedAvatars.map((p) => ({ bucket_id: "user-avatars", object_name: p })),
    ])
  );

  let removedPrivateCount = 0;
  let removedLegacyCount = 0;
  let removedAvatarCount = 0;
  const allCandidates = Array.from(candidateSet.values());

  if (allCandidates.length > 0) {
    const { data: verifyRaw, error: verifyErr } = await adminClient.rpc(
      "service_verify_deletable_image_paths",
      {
        p_user_id: userId,
        p_lease_token: leaseToken,
        p_candidates: allCandidates,
      }
    );
    if (verifyErr || !verifyRaw || typeof verifyRaw !== "object") {
      throw makeDiagnosticError("IMAGE_VERIFY_FAILED", "Failed to verify image ownership before deletion");
    }

    const verified = verifyRaw as {
      approved_paths?: Array<{ bucket_id?: unknown; object_name?: unknown }>;
    };
    const approved = filterVerifiedUserPaths(
      userId,
      Array.isArray(verified.approved_paths) ? verified.approved_paths : []
    );

    const approvedPrivate = approved
      .filter((x) => x.bucket_id === "user-recipe-images")
      .map((x) => x.object_name);
    const approvedLegacy = approved
      .filter((x) => x.bucket_id === "recipe-images")
      .map((x) => x.object_name);
    const approvedAvatars = approved
      .filter((x) => x.bucket_id === "user-avatars")
      .map((x) => x.object_name);

    if (approvedPrivate.length > 0) {
      const { error: rmErr } = await adminClient.storage
        .from("user-recipe-images")
        .remove(approvedPrivate);
      if (rmErr) {
        throw makeDiagnosticError("STORAGE_REMOVE_PRIVATE_FAILED", "Failed removing user-recipe-images");
      }
      removedPrivateCount = approvedPrivate.length;
    }
    if (approvedLegacy.length > 0) {
      const { error: rmLegacyErr } = await adminClient.storage
        .from("recipe-images")
        .remove(approvedLegacy);
      if (rmLegacyErr) {
        throw makeDiagnosticError("STORAGE_REMOVE_LEGACY_FAILED", "Failed removing legacy recipe-images");
      }
      removedLegacyCount = approvedLegacy.length;
    }
    if (approvedAvatars.length > 0) {
      const { error: rmAvatarErr } = await adminClient.storage
        .from("user-avatars")
        .remove(approvedAvatars);
      if (rmAvatarErr) {
        throw makeDiagnosticError("STORAGE_REMOVE_AVATAR_FAILED", "Failed removing user-avatars");
      }
      removedAvatarCount = approvedAvatars.length;
    }
  }

  const remainingPrivate = await listVerifiedUserBucketPaths(adminClient, "user-recipe-images", userId);
  const remainingLegacy = await listVerifiedUserBucketPaths(adminClient, "recipe-images", userId);
  const remainingAvatars = await listVerifiedUserBucketPaths(adminClient, "user-avatars", userId);
  if (remainingPrivate.length > 0 || remainingLegacy.length > 0 || remainingAvatars.length > 0) {
    throw makeDiagnosticError("STORAGE_STILL_REMAINS", "User image objects still present after removal");
  }

  const { error: stageStorageErr } = await adminClient.rpc("service_set_deletion_job_status", {
    p_user_id: userId,
    p_status: "storage_cleaned",
    p_stage: "storage_cleaned",
    p_error: null,
    p_lease_token: leaseToken,
  });
  if (stageStorageErr) {
    throw makeDiagnosticError("JOB_STAGE_STORAGE_UPDATE_FAILED", "Failed updating deletion job to storage_cleaned");
  }

  return { removedPrivateCount, removedLegacyCount, removedAvatarCount };
}

async function runServerReconciliation(
  adminClient: AdminSupabaseClient,
  reqBody: Record<string, unknown>,
  logError: (msg: string) => void
): Promise<Response> {
  const rawLimit = typeof reqBody.limit === "number" ? reqBody.limit : 25;
  const pLimit = Math.max(1, Math.min(100, Math.floor(rawLimit)));
  const rawMinAge = typeof reqBody.min_age_seconds === "number" ? reqBody.min_age_seconds : 0;
  const pMinAge = Math.max(0, Math.min(86400, Math.floor(rawMinAge)));

  const { data: listRaw, error: listErr } = await adminClient.rpc("service_list_incomplete_deletion_jobs", {
    p_limit: pLimit,
    p_min_age_seconds: pMinAge,
  });
  if (listErr || !Array.isArray(listRaw)) {
    logError(`[delete-account-reconcile] list failed code=${listErr?.code ?? "unknown"}`);
    return jsonResponse(500, {
      reconciled: false,
      code: "RECONCILE_LIST_FAILED",
      error: "Không thể truy vấn danh sách job xóa tài khoản cần đối soát.",
    });
  }

  const reconciledUserIds: string[] = [];
  const failedUserIds: string[] = [];

  for (const rawJob of listRaw) {
    if (!rawJob || typeof rawJob !== "object") continue;
    const job = rawJob as {
      user_id?: string;
      stage?: string;
      pending_image_paths?: Array<{ bucket_id?: unknown; object_name?: unknown }>;
    };
    const targetUid = typeof job.user_id === "string" ? job.user_id.trim().toLowerCase() : "";
    if (!targetUid || !UUID_REGEX.test(targetUid)) continue;

    const leaseToken = crypto.randomUUID();
    const { data: beginRaw, error: beginErr } = await adminClient.rpc("service_begin_reconcile_deletion_job", {
      p_user_id: targetUid,
      p_lease_token: leaseToken,
    });
    if (beginErr || !beginRaw || typeof beginRaw !== "object") {
      logError(`[delete-account-reconcile] begin failed uid=${targetUid} code=${beginErr?.code ?? "unknown"}`);
      failedUserIds.push(targetUid);
      continue;
    }

    const beginData = beginRaw as {
      action?: string;
      stage?: string;
      pending_image_paths?: Array<{ bucket_id?: unknown; object_name?: unknown }>;
    };
    if (beginData.action === "already_completed") {
      reconciledUserIds.push(targetUid);
      continue;
    }
    if (beginData.action !== "proceed") {
      continue;
    }

    let currentStage = beginData.stage ?? job.stage ?? "db_cleaned";
    try {
      if (currentStage === "db_cleaned") {
        const { data: collectRaw, error: collectErr } = await adminClient.rpc(
          "service_collect_and_detach_account_data",
          { p_user_id: targetUid, p_lease_token: leaseToken }
        );
        if (collectErr || !collectRaw || typeof collectRaw !== "object") {
          throw makeDiagnosticError("DB_CLEANUP_FAILED", "Reconcile collect/detach failed");
        }
        const collectData = collectRaw as {
          stage?: string;
          image_paths?: Array<{ bucket_id?: unknown; object_name?: unknown }>;
        };
        const seeds = filterVerifiedUserPaths(targetUid, [
          ...(Array.isArray(beginData.pending_image_paths) ? beginData.pending_image_paths : []),
          ...(Array.isArray(collectData.image_paths) ? collectData.image_paths : []),
        ]);
        await cleanVerifiedUserStorage(adminClient, targetUid, leaseToken, seeds);
        currentStage = "storage_cleaned";
      } else {
        // Với storage_cleaned / auth_deleted: xác minh lại thực tế Storage namespace của user đã sạch
        const remPriv = await listVerifiedUserBucketPaths(adminClient, "user-recipe-images", targetUid);
        const remLeg = await listVerifiedUserBucketPaths(adminClient, "recipe-images", targetUid);
        const remAvatars = await listVerifiedUserBucketPaths(adminClient, "user-avatars", targetUid);
        if (remPriv.length > 0 || remLeg.length > 0 || remAvatars.length > 0) {
          const leftovers = filterVerifiedUserPaths(targetUid, [
            ...remPriv.map((p) => ({ bucket_id: "user-recipe-images", object_name: p })),
            ...remLeg.map((p) => ({ bucket_id: "recipe-images", object_name: p })),
            ...remAvatars.map((p) => ({ bucket_id: "user-avatars", object_name: p })),
          ]);
          await cleanVerifiedUserStorage(adminClient, targetUid, leaseToken, leftovers);
        }
      }

      const authDelRes = await ensureAuthUserDeleted(adminClient, targetUid);
      if (!authDelRes.ok) {
        throw makeDiagnosticError(authDelRes.code ?? "AUTH_DELETE_FAILED", "Reconcile Auth cleanup failed");
      }
      currentStage = "auth_deleted";

      const { error: completeErr } = await adminClient.rpc("service_set_deletion_job_status", {
        p_user_id: targetUid,
        p_status: "completed",
        p_stage: "completed",
        p_error: null,
        p_lease_token: leaseToken,
      });
      if (completeErr) {
        throw makeDiagnosticError("JOB_COMPLETE_UPDATE_FAILED", "Reconcile completion RPC failed");
      }
      reconciledUserIds.push(targetUid);
    } catch (err) {
      const diag = err as Partial<InternalDiagnosticError>;
      const code = typeof diag?.internalCode === "string" ? diag.internalCode : "RECONCILE_ERROR";
      logError(`[delete-account-reconcile] failed uid=${targetUid} code=${code}`);
      await adminClient.rpc("service_set_deletion_job_status", {
        p_user_id: targetUid,
        p_status: "failed",
        p_stage: currentStage,
        p_error: code,
        p_lease_token: leaseToken,
      });
      failedUserIds.push(targetUid);
    }
  }

  return jsonResponse(200, {
    reconciled: true,
    inspected_count: listRaw.length,
    reconciled_count: reconciledUserIds.length,
    reconciled_user_ids: reconciledUserIds,
    failed_count: failedUserIds.length,
  });
}

export function createDeleteAccountHandler(deps: DeleteAccountDependencies) {
  const nowSeconds = deps.nowSeconds ?? (() => Math.floor(Date.now() / 1000));
  const logError = deps.logError ?? ((msg: string) => console.error(msg));

  return async function handleDeleteAccountRequest(req: Request): Promise<Response> {
    if (req.method === "OPTIONS") {
      return new Response("ok", { headers: corsHeaders });
    }
    if (req.method !== "POST") {
      return jsonResponse(405, {
        deleted: false,
        code: "METHOD_NOT_ALLOWED",
        error: "Phương thức không được hỗ trợ.",
      });
    }

    const { supabaseUrl, anonKey, serviceRoleKey, reconcileSecret } = deps.getConfig();
    if (!supabaseUrl || !anonKey || !serviceRoleKey) {
      return jsonResponse(500, {
        deleted: false,
        code: "SERVER_CONFIG_ERROR",
        error: "Dịch vụ tạm thời không khả dụng.",
      });
    }

    let reqBody: Record<string, unknown> = {};
    try {
      const rawText = await req.text();
      if (rawText.trim().length > 0) {
        const parsed = JSON.parse(rawText);
        if (!parsed || typeof parsed !== "object" || Array.isArray(parsed)) {
          return jsonResponse(400, {
            deleted: false,
            code: "INVALID_REQUEST",
            error: "Nội dung yêu cầu không hợp lệ.",
          });
        }
        reqBody = parsed as Record<string, unknown>;
      }
    } catch {
      return jsonResponse(400, {
        deleted: false,
        code: "INVALID_REQUEST",
        error: "Nội dung yêu cầu không đúng định dạng JSON.",
      });
    }

    const authHeader = req.headers.get("Authorization") ?? "";
    const bearerToken = authHeader.startsWith("Bearer ") ? authHeader.slice(7).trim() : "";
    const providedReconcileSecret = req.headers.get("x-yumie-reconcile-secret")?.trim() ?? "";

    // Kênh reconciliation CHỈ dành cho máy chủ (service_role hoặc bí mật nội bộ); từ chối mọi user thường & anon
    if (reqBody.action === "reconcile" || providedReconcileSecret.length > 0) {
      const [matchesServiceRole, matchesReconcileSecret] = await Promise.all([
        isEqualSecret(serviceRoleKey, bearerToken),
        isEqualSecret(reconcileSecret ?? "", providedReconcileSecret),
      ]);
      if (!matchesServiceRole && !matchesReconcileSecret) {
        return jsonResponse(403, {
          deleted: false,
          code: "RECONCILE_FORBIDDEN",
          error: "Tác vụ đối soát nội bộ chỉ dành cho máy chủ.",
        });
      }
      const adminClient = deps.createAdminClient(supabaseUrl, serviceRoleKey);
      return await runServerReconciliation(adminClient, reqBody, logError);
    }

    if (!bearerToken) {
      return jsonResponse(401, {
        deleted: false,
        code: "UNAUTHORIZED",
        error: "Thiếu phiên đăng nhập hợp lệ.",
      });
    }

    const callerClient = deps.createCallerClient(supabaseUrl, anonKey, authHeader);
    const { data: userData, error: userErr } = await callerClient.auth.getUser();
    const callerUser = userData?.user;
    if (userErr || !callerUser?.id || !UUID_REGEX.test(callerUser.id.trim())) {
      return jsonResponse(401, {
        deleted: false,
        code: "SESSION_INVALID",
        error: "Phiên đăng nhập không hợp lệ hoặc đã hết hạn.",
      });
    }

    // Luôn lấy userId duy nhất từ JWT đã xác minh — bỏ qua mọi user_id truyền từ body client
    const userId = callerUser.id.trim().toLowerCase();
    const anonClient = deps.createAnonClient(supabaseUrl, anonKey);
    const reauthCheck = await verifyReauthentication(reqBody, callerUser, anonClient, nowSeconds());
    if (reauthCheck.failureResponse) {
      return reauthCheck.failureResponse;
    }

    const adminClient = deps.createAdminClient(supabaseUrl, serviceRoleKey);
    const leaseToken = crypto.randomUUID();

    // Bước 1: Chiếm lease xử lý xóa tài khoản & kiểm tra trạng thái retry/xác thực lại
    const { data: beginRaw, error: beginErr } = await adminClient.rpc("service_begin_account_deletion", {
      p_user_id: userId,
      p_lease_token: leaseToken,
      p_reauth_verified: reauthCheck.verified,
      p_reauth_ttl_seconds: 600,
    });
    if (beginErr || !beginRaw || typeof beginRaw !== "object") {
      logError(`[delete-account] begin failed uid=${userId} code=${beginErr?.code ?? "unknown"}`);
      return jsonResponse(500, {
        deleted: false,
        code: "DELETION_INIT_FAILED",
        error: "Chưa thể khởi tạo quy trình xóa tài khoản lúc này. Vui lòng thử lại sau.",
      });
    }

    const beginData = beginRaw as {
      action?: string;
      stage?: string;
      status?: string;
      pending_image_paths?: Array<{ bucket_id?: unknown; object_name?: unknown }>;
    };

    if (beginData.action === "already_completed") {
      return jsonResponse(409, {
        deleted: false,
        code: "ALREADY_COMPLETED",
        error: "Tài khoản này đã được xóa trước đó.",
      });
    }
    if (beginData.action === "in_progress") {
      return jsonResponse(409, {
        deleted: false,
        code: "DELETION_IN_PROGRESS",
        error: "Yêu cầu xóa tài khoản đang được xử lý. Vui lòng đợi trong giây lát.",
      });
    }
    if (beginData.action === "reauth_required") {
      return jsonResponse(403, {
        deleted: false,
        code: "REAUTH_REQUIRED",
        error: "Yêu cầu xác thực lại danh tính trước khi xóa vĩnh viễn tài khoản.",
      });
    }
    if (beginData.action !== "proceed") {
      return jsonResponse(500, {
        deleted: false,
        code: "DELETION_STATE_ERROR",
        error: "Không thể xác định trạng thái xóa tài khoản. Vui lòng thử lại.",
      });
    }

    let removedPrivateCount = 0;
    let removedLegacyCount = 0;
    let removedAvatarCount = 0;
    let currentStage = beginData.stage ?? "locking";
    let authDeleted = false;

    try {
      const candidateSet = new Map<string, VerifiedBucketPath>();
      const addCandidates = (items: VerifiedBucketPath[]) => {
        for (const item of items) {
          candidateSet.set(`${item.bucket_id}:${item.object_name}`, item);
        }
      };

      if (Array.isArray(beginData.pending_image_paths)) {
        addCandidates(filterVerifiedUserPaths(userId, beginData.pending_image_paths));
      }

      // Bước 2: Liệt kê ảnh hợp lệ trong namespace người dùng từ Storage (bỏ placeholder)
      const listedPrivate = await listVerifiedUserBucketPaths(adminClient, "user-recipe-images", userId);
      const listedLegacy = await listVerifiedUserBucketPaths(adminClient, "recipe-images", userId);
      const listedAvatars = await listVerifiedUserBucketPaths(adminClient, "user-avatars", userId);
      addCandidates(
        filterVerifiedUserPaths(userId, [
          ...listedPrivate.map((p) => ({ bucket_id: "user-recipe-images", object_name: p })),
          ...listedLegacy.map((p) => ({ bucket_id: "recipe-images", object_name: p })),
          ...listedAvatars.map((p) => ({ bucket_id: "user-avatars", object_name: p })),
        ])
      );

      // Bước 3: Thu thập từ DB, bảo lưu pending_image_paths, gỡ tham chiếu & xóa dữ liệu DB (idempotent khi recovery)
      const { data: collectRaw, error: collectErr } = await adminClient.rpc(
        "service_collect_and_detach_account_data",
        { p_user_id: userId, p_lease_token: leaseToken }
      );
      if (collectErr || !collectRaw || typeof collectRaw !== "object") {
        throw makeDiagnosticError(
          collectErr?.code === "PT409" ? "LEASE_CONFLICT" : "DB_CLEANUP_FAILED",
          "Database account cleanup failed",
          collectErr?.code === "PT409"
            ? {
                publicStatus: 409,
                publicCode: "DELETION_IN_PROGRESS",
                publicMessage: "Yêu cầu xóa tài khoản đang được xử lý ở phiên khác.",
              }
            : undefined
        );
      }

      const collectData = collectRaw as {
        stage?: string;
        image_paths?: Array<{ bucket_id?: unknown; object_name?: unknown }>;
      };
      if (Array.isArray(collectData.image_paths)) {
        addCandidates(filterVerifiedUserPaths(userId, collectData.image_paths));
      }

      // Bước 4: Xóa & xác nhận sạch Storage nếu chưa hoàn tất stage storage_cleaned
      currentStage = collectData.stage ?? beginData.stage ?? "db_cleaned";
      if (currentStage !== "storage_cleaned" && currentStage !== "auth_deleted" && currentStage !== "completed") {
        const cleanRes = await cleanVerifiedUserStorage(
          adminClient,
          userId,
          leaseToken,
          Array.from(candidateSet.values())
        );
        removedPrivateCount = cleanRes.removedPrivateCount;
        removedLegacyCount = cleanRes.removedLegacyCount;
        removedAvatarCount = cleanRes.removedAvatarCount;
        currentStage = "storage_cleaned";
      }

      // Bước 5: Xóa danh tính trong Supabase Auth (không tác động tài khoản Google gốc bên ngoài)
      if (currentStage !== "auth_deleted" && currentStage !== "completed") {
        const authDelRes = await ensureAuthUserDeleted(adminClient, userId);
        if (!authDelRes.ok) {
          throw makeDiagnosticError(authDelRes.code ?? "AUTH_DELETE_FAILED", "Failed deleting user from Auth");
        }
        currentStage = "auth_deleted";
      }
      authDeleted = true;

      // Bước 6: Kiểm tra bắt buộc kết quả RPC đánh dấu completed trước khi báo xóa thành công
      const { error: completeErr } = await adminClient.rpc("service_set_deletion_job_status", {
        p_user_id: userId,
        p_status: "completed",
        p_stage: "completed",
        p_error: null,
        p_lease_token: leaseToken,
      });
      if (completeErr) {
        throw makeDiagnosticError("JOB_COMPLETE_UPDATE_FAILED", "Failed finalizing completed status");
      }

      return jsonResponse(200, {
        deleted: true,
        user_id: userId,
        removed_private_images: removedPrivateCount,
        removed_legacy_images: removedLegacyCount,
        removed_avatar_images: removedAvatarCount,
      });
    } catch (err) {
      const diag = err as Partial<InternalDiagnosticError>;
      const internalCode = typeof diag?.internalCode === "string" ? diag.internalCode : "INTERNAL_CLEANUP_ERROR";
      logError(`[delete-account] failed uid=${userId} code=${internalCode}`);

      if (diag?.publicStatus === 409) {
        return jsonResponse(409, {
          deleted: false,
          code: diag.publicCode ?? "DELETION_IN_PROGRESS",
          error: diag.publicMessage ?? "Yêu cầu xóa tài khoản đang được xử lý ở phiên khác.",
        });
      }

      const { error: failStatusErr } = await adminClient.rpc("service_set_deletion_job_status", {
        p_user_id: userId,
        p_status: "failed",
        p_stage: authDeleted ? "auth_deleted" : currentStage,
        p_error: internalCode,
        p_lease_token: leaseToken,
      });
      if (failStatusErr) {
        logError(`[delete-account] secondary job failure update failed uid=${userId} code=${failStatusErr.code ?? "unknown"}`);
      }

      return jsonResponse(diag?.publicStatus ?? 500, {
        deleted: false,
        retryable: true,
        code: diag?.publicCode ?? "CLEANUP_INCOMPLETE",
        error:
          diag?.publicMessage ??
          "Chưa thể hoàn tất xóa tài khoản trên máy chủ. Tài khoản đã tạm khóa ghi mới; vui lòng thử lại để dọn dẹp hoàn toàn.",
      });
    }
  };
}
