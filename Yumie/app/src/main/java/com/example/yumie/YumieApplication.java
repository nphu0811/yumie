package com.example.yumie;

import android.app.Application;

import com.example.yumie.utils.ThemeHelper;

/**
 * Application khởi tạo sớm giao diện Sáng / Tối đã lưu trước khi mở Activity.
 */
public class YumieApplication extends Application {

    @Override
    public void onCreate() {
        super.onCreate();
        ThemeHelper.applySavedTheme(this);
    }
}
