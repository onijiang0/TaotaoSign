package com.mangi.taotaosign.model.modelFieldExt;
import android.content.Context;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;
import androidx.core.content.ContextCompat;
import com.mangi.taotaosign.R;
import com.mangi.taotaosign.model.ModelField;
import com.mangi.taotaosign.ui.widget.StringDialog;
public class StringModelField extends ModelField<String> {
    public StringModelField(String code, String name, String value) {
        super(code, name, value);
    }
    /**
     * 带说明文字的构造函数（说明显示在按钮下方，用于解释用法）
     */
    public StringModelField(String code, String name, String value, String desc) {
        super(code, name, value, desc);
    }
    @Override
    public String getType() {
        return "STRING";
    }
    @Override
    public String getConfigValue() {
        return value;
    }
    @Override
    public void setConfigValue(String configValue) {
        value = configValue;
    }
    @Override
    public View getView(Context context) {
        Button btn = new Button(context);
        btn.setText(getName());
        btn.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        btn.setTextColor(ContextCompat.getColor(context, R.color.selection_color));
        btn.setBackground(ContextCompat.getDrawable(context, R.drawable.dialog_list_button));
        btn.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        btn.setMinHeight(150);
        btn.setMaxHeight(180);
        btn.setPaddingRelative(40, 0, 40, 0);
        btn.setAllCaps(false);
        btn.setOnClickListener(v -> StringDialog.showEditDialog(v.getContext(), ((Button) v).getText(), this));

        String desc = getDesc();
        if (desc == null || desc.trim().isEmpty()) {
            return btn;
        }
        // 有说明文字时，在按钮下方补一行灰色小字
        LinearLayout container = new LinearLayout(context);
        container.setOrientation(LinearLayout.VERTICAL);
        container.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        container.addView(btn);

        TextView tv = new TextView(context);
        tv.setText(desc);
        tv.setTextSize(12f);
        tv.setAlpha(0.6f);
        tv.setPaddingRelative(48, 0, 48, 24);
        tv.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        container.addView(tv);
        return container;
    }
}
