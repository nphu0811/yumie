package com.example.yumie.utils;

import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.Objects;

/**
 * Helper kiểm tra hợp lệ và so sánh thay đổi so với giá trị gốc (baseline)
 * cho màn hình Thông tin tài khoản (AccountInfoActivity).
 */
public final class AccountInputValidator {

    public static class AccountBaseline {
        public final String displayName;
        public final String phone;
        public final String birthDate;

        public AccountBaseline(String displayName, String phone, String birthDate) {
            this.displayName = normalizeName(displayName);
            this.phone = normalizeOptional(phone);
            this.birthDate = normalizeOptional(birthDate);
        }
    }

    private AccountInputValidator() {
    }

    public static String normalizeName(String raw) {
        if (raw == null) {
            return "";
        }
        return raw.trim().replaceAll("\\s+", " ");
    }

    public static String normalizeOptional(String raw) {
        if (raw == null) {
            return "";
        }
        return raw.trim();
    }

    public static boolean isValidDisplayName(String name) {
        String clean = normalizeName(name);
        return !clean.isEmpty() && clean.length() <= 80;
    }

    public static boolean isValidOptionalPhone(String phone) {
        String clean = normalizeOptional(phone);
        if (clean.isEmpty()) {
            return true;
        }
        return clean.matches("^[0-9+\\s().-]{6,20}$");
    }

    public static boolean isValidOptionalBirthDate(String birthDateIso) {
        String clean = normalizeOptional(birthDateIso);
        if (clean.isEmpty()) {
            return true;
        }
        if (!clean.matches("^\\d{4}-\\d{2}-\\d{2}$")) {
            return false;
        }
        SimpleDateFormat sdf = new SimpleDateFormat("yyyy-MM-dd", Locale.US);
        sdf.setLenient(false);
        try {
            Date parsed = sdf.parse(clean);
            Date min = sdf.parse("1900-01-01");
            Date now = new Date();
            return parsed != null && min != null && !parsed.before(min) && !parsed.after(now);
        } catch (ParseException e) {
            return false;
        }
    }

    public static boolean hasMeaningfulChanges(
            AccountBaseline baseline,
            String currentName,
            String currentPhone,
            String currentBirthDate
    ) {
        if (baseline == null) {
            return false;
        }
        return !Objects.equals(baseline.displayName, normalizeName(currentName))
                || !Objects.equals(baseline.phone, normalizeOptional(currentPhone))
                || !Objects.equals(baseline.birthDate, normalizeOptional(currentBirthDate));
    }

    public static boolean canEnableUpdateButton(
            AccountBaseline baseline,
            String currentName,
            String currentPhone,
            String currentBirthDate
    ) {
        return hasMeaningfulChanges(baseline, currentName, currentPhone, currentBirthDate)
                && isValidDisplayName(currentName)
                && isValidOptionalPhone(currentPhone)
                && isValidOptionalBirthDate(currentBirthDate);
    }
}
