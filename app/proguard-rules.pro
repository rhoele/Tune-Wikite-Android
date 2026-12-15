# Tune Wikite Release R8 / ProGuard 规则
# 说明：本项目未引入 Gson/Moshi/kotlinx.serialization，JSON 解析全部走 org.json；
# 仅需重点保护 WebView @JavascriptInterface 桥接类、反射调用与堆栈可读性。

# 保留异常堆栈行号与源文件名（便于线上崩溃排查）
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile

# 保留注解与泛型签名（Compose / AndroidX / JavascriptInterface 必需）
-keepattributes *Annotation*,Signature,InnerClasses,EnclosingMethod

# 1) WebView JS Bridge（LucidaBrowser 与 NetEaseWatchman 易盾令牌）
-keepclassmembers class * {
    @android.webkit.JavascriptInterface <methods>;
}
-keep class com.auramusic.wiki.classic.LucidaBrowser$Bridge { *; }
-keep class com.auramusic.wiki.classic.NetEaseWatchman$Bridge { *; }

# 2) 自定义 View（供 XML layout 反射构造）
-keep public class com.auramusic.wiki.classic.** extends android.view.View {
    public <init>(android.content.Context);
    public <init>(android.content.Context, android.util.AttributeSet);
    public <init>(android.content.Context, android.util.AttributeSet, int);
}

# 3) COUI 2.1.0 运行时着色器 / Backdrop 节点兜底（防止无 consumer-rules 的 AAR 内部反射或动态调用被误裁）
-keep class io.github.suqi8.coui.kmp.blur.** { *; }
-keep class io.github.suqi8.coui.kmp.shader.** { *; }

# 4) Cronet / Play Services 动态提供者反射入口保护
-keep class org.chromium.net.** { *; }
-dontwarn org.chromium.net.**
