// Supabase Edge Function entrypoint: delete-account
// 1. Xác thực caller qua Authorization Bearer JWT -> auth.getUser() (bỏ qua mọi user_id từ body).
// 2. Bắt buộc xác thực lại (Email/Password hoặc Google id_token + nonce khớp tài khoản).
// 3. Chiếm lease trên private.account_deletion_jobs -> khóa ghi/upload đa thiết bị.
// 4. Thu thập, kiểm tra chặt chẽ quyền sở hữu ảnh, dọn DB, dọn Storage, xóa Auth user
//    và chỉ báo deleted=true khi mọi giai đoạn + cập nhật job đều thành công.

import { createClient } from "https://esm.sh/@supabase/supabase-js@2";
import { createDeleteAccountHandler } from "./handler.ts";

const handler = createDeleteAccountHandler({
  getConfig() {
    return {
      supabaseUrl: Deno.env.get("SUPABASE_URL") ?? "",
      anonKey: Deno.env.get("SUPABASE_ANON_KEY") ?? "",
      serviceRoleKey: Deno.env.get("SUPABASE_SERVICE_ROLE_KEY") ?? "",
      reconcileSecret: Deno.env.get("DELETE_ACCOUNT_RECONCILE_SECRET") ?? "",
    };
  },
  createCallerClient(url: string, anonKey: string, authHeader: string) {
    return createClient(url, anonKey, {
      global: { headers: { Authorization: authHeader } },
      auth: { persistSession: false, autoRefreshToken: false },
    }) as never;
  },
  createAnonClient(url: string, anonKey: string) {
    return createClient(url, anonKey, {
      auth: { persistSession: false, autoRefreshToken: false },
    }) as never;
  },
  createAdminClient(url: string, serviceRoleKey: string) {
    return createClient(url, serviceRoleKey, {
      auth: { persistSession: false, autoRefreshToken: false },
    }) as never;
  },
});

Deno.serve(handler);
