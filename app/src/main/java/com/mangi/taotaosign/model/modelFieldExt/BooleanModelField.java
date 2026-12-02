package com.mangi.taotaosign.model.modelFieldExt;
import android.annotation.SuppressLint;
import android.content.Context;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.Switch;
import android.widget.TextView;
import com.mangi.taotaosign.R;
import com.mangi.taotaosign.model.ModelField;
public class BooleanModelField extends ModelField<Boolean> {
  /**
   * 构造函数，初始化 BooleanModelField 对象
   *
   * @param code 字段代码
   * @param name 字段名称
   * @param value 字段初始值
   */
  public BooleanModelField(String code, String name, Boolean value) {
    super(code, name, value); // 调用父类构造函数
  }
  /**
   * 构造函数，带说明文字
   *
   * @param code  字段代码
   * @param name  字段名称
   * @param value 字段初始值
   * @param desc  说明文字（显示在开关下方，用于解释「什么情况下才需要开」）
   */
  public BooleanModelField(String code, String name, Boolean value, String desc) {
    super(code, name, value, desc);
  }
  /**
   * 获取字段类型
   *
   * @return 字段类型字符串
   */
  @Override
  public String getType() {
    return "BOOLEAN"; // 返回字段类型
  }
  /**
   * 创建并返回 Switch 视图。
   * 有 desc 时，在开关下方额外渲染一行灰色说明文字。
   *
   * @param context 上下文对象
   * @return 生成的视图
   */
  @Override
  public View getView(Context context) {
    @SuppressLint("UseSwitchCompatOrMaterialCode") Switch sw = new Switch(context); // 创建 Switch 控件
    sw.setText(getName()); // 设置 Switch 的文本为字段名称
    sw.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)); // 设置布局参数
    sw.setMinHeight(150); // 设置最小高度
    sw.setMaxHeight(180); // 设置最大高度
    sw.setPaddingRelative(40, 0, 40, 0); // 设置左右内边距
    sw.setChecked(Boolean.TRUE.equals(getValue())); // 根据字段值设置 Switch 的选中状态
    // 设置按钮和轨道样式
//    sw.setThumbResource(R.drawable.switch_thumb);
    sw.setTrackResource(R.drawable.switch_track);
    // 设置点击监听器，更新字段值
    sw.setOnClickListener(v -> setObjectValue(((Switch) v).isChecked()));

    String desc = getDesc();
    if (desc == null || desc.trim().isEmpty()) {
      return sw; // 没有说明文字时保持原有外观
    }

    // 有说明文字：包一层竖向容器，开关在上、说明在下
    LinearLayout container = new LinearLayout(context);
    container.setOrientation(LinearLayout.VERTICAL);
    container.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
    container.addView(sw);

    TextView tv = new TextView(context);
    tv.setText(desc);
    tv.setTextSize(12f);
    tv.setAlpha(0.6f);
    tv.setPaddingRelative(48, 0, 48, 24);
    tv.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
    container.addView(tv);
    return container; // 返回带说明的视图
  }
}
