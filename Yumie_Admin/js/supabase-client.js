/* ==========================================================================
   YUMIE ADMIN — SUPABASE CLIENT INITIALIZATION (js/supabase-client.js)
   --------------------------------------------------------------------------
   Security rules:
   - Uses ONLY Supabase Project URL and Publishable Key on the frontend.
   - NEVER include database password, service_role key, or secret key here.
   - Session persistence and token refresh are managed by Supabase Auth SDK.
   ========================================================================== */

(function () {
  'use strict';

  const DEFAULT_SUPABASE_URL = 'https://piwsivlnxrmxltcdihch.supabase.co';
  const DEFAULT_SUPABASE_PUBLISHABLE_KEY = 'sb_publishable_JztEeZY3z_S_5rHZSYYSug_-jmPBqBC';

  const runtimeConfig = window.YUMIE_SUPABASE_CONFIG || {};
  const SUPABASE_URL = runtimeConfig.url || DEFAULT_SUPABASE_URL;
  const SUPABASE_PUBLISHABLE_KEY = runtimeConfig.publishableKey || DEFAULT_SUPABASE_PUBLISHABLE_KEY;

  let clientInstance = null;

  function createSupabaseClient() {
    if (clientInstance) {
      return clientInstance;
    }

    if (!window.supabase || typeof window.supabase.createClient !== 'function') {
      throw new Error('Không thể khởi tạo Supabase SDK trên trình duyệt.');
    }

    clientInstance = window.supabase.createClient(SUPABASE_URL, SUPABASE_PUBLISHABLE_KEY, {
      auth: {
        persistSession: true,
        autoRefreshToken: true,
        detectSessionInUrl: true
      }
    });

    return clientInstance;
  }

  function getSupabaseClient() {
    return createSupabaseClient();
  }

  window.YumieSupabase = {
    SUPABASE_URL: SUPABASE_URL,
    getClient: getSupabaseClient
  };
})();
