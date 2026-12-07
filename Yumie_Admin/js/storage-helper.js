/* Recipe image Storage API + recovery journal. Never overwrites an existing object. */
(function () {
  'use strict';
  const BUCKET = 'recipe-images';
  const MAX_BYTES = 5 * 1024 * 1024;
  const MIME_EXTENSIONS = { 'image/jpeg': 'jpg', 'image/png': 'png', 'image/webp': 'webp' };
  const journalKey = 'yumie.pending-images:' + window.YumieSupabase.SUPABASE_URL;

  function readJournal() {
    const data = JSON.parse(window.localStorage.getItem(journalKey) || '[]');
    if (!Array.isArray(data)) throw new Error('Nhật ký ảnh tải lên không hợp lệ. Chưa xóa ảnh nào.');
    for (let i = 0; i < data.length; i += 1) {
      if (!/^system\/[0-9a-f-]{36}\.(jpg|png|webp)$/.test(data[i].path)) throw new Error('Đường dẫn ảnh trong nhật ký không hợp lệ.');
    }
    return data;
  }

  function remember(upload) {
    const journal = readJournal();
    for (let i = journal.length - 1; i >= 0; i -= 1) {
      if (journal[i].path === upload.path) journal.splice(i, 1);
    }
    journal.push(upload);
    // If recovery cannot be persisted, fail BEFORE uploading a new object.
    window.localStorage.setItem(journalKey, JSON.stringify(journal));
  }

  function forget(path) {
    const journal = readJournal();
    const remaining = [];
    for (let i = 0; i < journal.length; i += 1) {
      if (journal[i].path !== path) remaining.push(journal[i]);
    }
    window.localStorage.setItem(journalKey, JSON.stringify(remaining));
  }

  async function requireAdmin() {
    const response = await window.YumieSupabase.getClient().rpc('my_admin_status');
    if (response.error) throw response.error;
    const value = response.data;
    if (!(value === true || value && (value.is_admin === true || value.my_admin_status === true))) {
      throw { code: '42501', message: 'Chỉ Admin được quản lý ảnh hệ thống.' };
    }
  }

  async function validateFile(file) {
    if (!file || !MIME_EXTENSIONS[file.type]) return { valid: false, message: 'Chỉ nhận ảnh JPEG, PNG hoặc WebP.' };
    if (file.size <= 0 || file.size > MAX_BYTES) return { valid: false, message: 'Ảnh phải có dung lượng lớn hơn 0 và tối đa 5 MB.' };
    const bytes = new Uint8Array(await file.slice(0, 12).arrayBuffer());
    const jpeg = bytes[0] === 255 && bytes[1] === 216 && bytes[2] === 255;
    const png = bytes[0] === 137 && bytes[1] === 80 && bytes[2] === 78 && bytes[3] === 71 && bytes[4] === 13 && bytes[5] === 10 && bytes[6] === 26 && bytes[7] === 10;
    const webp = String.fromCharCode.apply(null, bytes.slice(0, 4)) === 'RIFF' && String.fromCharCode.apply(null, bytes.slice(8, 12)) === 'WEBP';
    if (!(file.type === 'image/jpeg' && jpeg || file.type === 'image/png' && png || file.type === 'image/webp' && webp)) {
      return { valid: false, message: 'Nội dung tệp không khớp định dạng ảnh đã chọn.' };
    }
    if (typeof window.createImageBitmap === 'function') {
      let bitmap;
      try {
        bitmap = await window.createImageBitmap(file);
        if (bitmap.width > 8192 || bitmap.height > 8192) return { valid: false, message: 'Chiều rộng/cao ảnh tối đa 8192 pixel.' };
      } catch (_error) {
        return { valid: false, message: 'Không đọc được nội dung ảnh. Hãy chọn ảnh khác.' };
      } finally {
        if (bitmap) bitmap.close();
      }
    }
    return { valid: true, message: '' };
  }

  async function uploadImage(file) {
    let upload = null;
    try {
      const validation = await validateFile(file);
      if (!validation.valid) return { data: null, error: { type: 'validation', message: validation.message } };
      await requireAdmin();
      const client = window.YumieSupabase.getClient();
      const path = 'system/' + window.crypto.randomUUID() + '.' + MIME_EXTENSIONS[file.type];
      const publicUrl = client.storage.from(BUCKET).getPublicUrl(path).data.publicUrl;
      upload = { path: path, publicUrl: publicUrl, state: 'uploading', createdAt: new Date().toISOString() };
      remember(upload);
      const response = await client.storage.from(BUCKET).upload(path, file, { contentType: file.type, upsert: false, cacheControl: '3600' });
      if (response.error) {
        const status = Number(response.error.statusCode || response.error.status || 0);
        if (status >= 400 && status < 500 && status !== 408) {
          // Rejected request (including a UUID collision): never delete a pre-existing object.
          forget(upload.path);
        } else {
          // A lost response may still correspond to a successful upload. Preserve the path.
          upload.state = 'uncertain';
          remember(upload);
        }
        throw response.error;
      }
      upload.state = 'uploaded';
      remember(upload);
      return { data: upload, error: null };
    } catch (error) {
      const classified = window.YumieRecipeDao.classifyError(error);
      const status = Number(error.statusCode || error.status || 0);
      if (status >= 400 && status < 500) {
        classified.type = 'upload_error';
        classified.message = 'Không thể tải ảnh lên: ' + (error.message || 'Yêu cầu bị từ chối.');
      }
      if (status === 404 || String(error.message || '').toLowerCase().indexOf('bucket not found') !== -1) {
        classified.type = 'missing_bucket';
        classified.message = 'Chưa có bucket recipe-images. Hãy kiểm tra migration 003 trước khi upload.';
      } else if (status === 403 || status === 401) {
        classified.type = status === 403 ? 'forbidden' : 'unauthenticated';
      }
      return { data: upload, error: classified };
    }
  }

  async function discardUpload(upload, allowUncertain) {
    try {
      await requireAdmin();
      const journal = readJournal();
      let tracked = null;
      for (let i = 0; i < journal.length; i += 1) {
        if (journal[i].path === upload.path) tracked = journal[i];
      }
      if (!tracked) return { data: null, error: { type: 'validation', message: 'Chỉ dọn các ảnh do phiên Admin này ghi nhận trong nhật ký.' } };
      if (tracked.state === 'committed') {
        forget(tracked.path);
        return { data: { retained: true }, error: null };
      }
      const client = window.YumieSupabase.getClient();
      const canonicalUrl = client.storage.from(BUCKET).getPublicUrl(tracked.path).data.publicUrl;
      const references = await client.from('recipes').select('id', { count: 'exact', head: true }).eq('image_url', canonicalUrl);
      if (references.error) throw references.error;
      if (Number(references.count || 0) > 0) {
        forget(tracked.path);
        return { data: { retained: true }, error: null };
      }
      if ((tracked.state === 'uncertain' || tracked.state === 'uploading') && !allowUncertain) {
        return { data: null, error: { type: 'uncertain', message: 'Có yêu cầu chưa xác định kết quả. Chờ yêu cầu kết thúc, tải lại công thức và dùng nút dọn ảnh để kiểm tra lại.' } };
      }
      const response = await client.storage.from(BUCKET).remove([tracked.path]);
      if (response.error) throw response.error;
      // Storage may silently affect zero rows under RLS. Require a deleted path in the response.
      const removed = response.data || [];
      let found = false;
      for (let i = 0; i < removed.length; i += 1) {
        if (removed[i].name === tracked.path) found = true;
      }
      if (!found) {
        const filename = tracked.path.slice('system/'.length);
        const listing = await client.storage.from(BUCKET).list('system', { search: filename, limit: 10 });
        if (listing.error) throw listing.error;
        const matches = listing.data || [];
        let exists = false;
        for (let i = 0; i < matches.length; i += 1) {
          if (matches[i].name === filename) exists = true;
        }
        if (!exists) {
          forget(tracked.path);
          return { data: { removed: true }, error: null };
        }
        return { data: null, error: { type: 'cleanup_pending', message: 'Storage chưa xác nhận xóa ảnh. Giữ nhật ký để Admin kiểm tra lại.' } };
      }
      forget(tracked.path);
      return { data: { removed: true }, error: null };
    } catch (error) {
      return { data: null, error: window.YumieRecipeDao.classifyError(error) };
    }
  }

  function markUncertain(upload) {
    remember(Object.assign({}, upload, { state: 'uncertain' }));
  }

  function markCommitted(upload) {
    // Save success must not be treated as failed if local journal cleanup fails.
    try { forget(upload.path); } catch (_error) { /* Reference checks keep this image safe during later cleanup. */ }
  }

  async function cleanupPending() {
    const journal = readJournal();
    const errors = [];
    let removed = 0;
    let retained = 0;
    for (let i = 0; i < journal.length; i += 1) {
      // Deliberate manual recovery after the Admin has checked the earlier request ended.
      const result = await discardUpload(journal[i], true);
      if (result.error) errors.push(result.error.message);
      else if (result.data.removed) removed += 1;
      else retained += 1;
    }
    return { removed: removed, retained: retained, errors: errors };
  }

  window.YumieStorage = {
    BUCKET: BUCKET, MAX_BYTES: MAX_BYTES, validateFile: validateFile, uploadImage: uploadImage,
    discardUpload: discardUpload, markUncertain: markUncertain, markCommitted: markCommitted,
    cleanupPending: cleanupPending
  };
})();
