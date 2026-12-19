package net.kdt.pojavlaunch.fragments;

import android.content.Context;
import android.os.Bundle;
import android.view.View;
import android.widget.EditText;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;

import net.kdt.pojavlaunch.R;
import net.kdt.pojavlaunch.Tools;
import net.kdt.pojavlaunch.extra.ExtraConstants;
import net.kdt.pojavlaunch.extra.ExtraCore;

import java.io.File;
import java.util.regex.Pattern;

public class LocalLoginFragment extends Fragment {
    public static final String TAG = "LOCAL_LOGIN_FRAGMENT";

    private static final Pattern USERNAME_VALIDATION_PATTERN = Pattern.compile("^[a-zA-Z0-9_]+$");
    private EditText mUsernameEditText;

    public LocalLoginFragment(){
        super(R.layout.fragment_local_login);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        mUsernameEditText = view.findViewById(R.id.login_edit_email);
        view.findViewById(R.id.login_button).setOnClickListener(v -> {
            String username = getTrimmedUsername();
            if(!checkEditText(username)) {
                Context context = v.getContext();
                Tools.dialog(context, context.getString(R.string.local_login_bad_username_title), context.getString(R.string.local_login_bad_username_text));
                return;
            }

            ExtraCore.setValue(ExtraConstants.MOJANG_LOGIN_TODO, new String[]{
                    username, "" });

            Tools.backToMainMenu(requireActivity());
        });
    }

    private String getTrimmedUsername() {
        CharSequence raw = mUsernameEditText.getText();
        return raw == null ? "" : raw.toString().trim();
    }

    /** @return Whether the username is valid syntax for an offline/local Minecraft profile */
    public static boolean isValidOfflineUsername(String text) {
        if (text == null) {
            return false;
        }
        String trimmed = text.trim();
        return trimmed.length() >= 3
                && trimmed.length() <= 16
                && USERNAME_VALIDATION_PATTERN.matcher(trimmed).matches();
    }

    /** @return Whether the username is eligible to create a new offline/local account */
    private boolean checkEditText(String username) {
        return isValidOfflineUsername(username)
                && !new File(Tools.DIR_ACCOUNT_NEW + "/" + username + ".json").exists();
    }
}
