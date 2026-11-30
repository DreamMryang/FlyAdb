import android.content.Context;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.drawable.Drawable;
import android.os.Looper;
import android.util.Base64;
import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.InputStreamReader;
import java.io.PrintWriter;

/**
 * 运行在目标设备 ADB Shell 用户态下的轻量级应用信息探针。
 *
 * 复用内置 Scrcpy 服务端的 `Workarounds` 与 `FakeContext` 环境，
 * 通过标准输入输出行协议向宿主机高速返回已安装应用列表与 PNG 图标数据。
 */
public final class FlyAppsProbe {
    /** 导出图标的固定宽高像素尺寸。 */
    private static final int ICON_SIZE = 96;

    /**
     * 将字节数组编码为无换行的 Base64 字符串。
     */
    private static String encode(byte[] data) {
        return Base64.encodeToString(data, Base64.NO_WRAP);
    }

    /**
     * 根据设备形态（电视端 Leanback 或常规移动设备）查找指定包名的启动 Intent。
     */
    private static Intent launcher(PackageManager pm, String packageName, boolean television) {
        Intent intent =
                television
                        ? pm.getLeanbackLaunchIntentForPackage(packageName)
                        : pm.getLaunchIntentForPackage(packageName);
        if (intent == null) {
            intent =
                    television
                            ? pm.getLaunchIntentForPackage(packageName)
                            : pm.getLeanbackLaunchIntentForPackage(packageName);
        }
        return intent;
    }

    /**
     * 探针进程入口：初始化伪造上下文并循环响应宿主机 `LIST`、`ICON` 与 `QUIT` 指令。
     */
    public static void main(String[] args) throws Exception {
        Looper.prepareMainLooper();
        Class.forName("com.genymobile.scrcpy.Workarounds").getMethod("apply").invoke(null);
        Context context =
                (Context)
                        Class.forName("com.genymobile.scrcpy.FakeContext")
                                .getMethod("get")
                                .invoke(null);
        PackageManager pm = context.getPackageManager();
        boolean television = pm.hasSystemFeature(PackageManager.FEATURE_LEANBACK);
        BufferedReader input = new BufferedReader(new InputStreamReader(System.in, "UTF-8"));
        PrintWriter output = new PrintWriter(System.out, true);
        output.println("READY");
        String command;
        while ((command = input.readLine()) != null) {
            if (command.equals("LIST")) {
                for (ApplicationInfo app :
                        pm.getInstalledApplications(PackageManager.GET_DISABLED_COMPONENTS)) {
                    String label = pm.getApplicationLabel(app).toString();
                    Intent launch = launcher(pm, app.packageName, television);
                    if (launch != null && launch.getComponent() != null) {
                        try {
                            label =
                                    pm.getActivityInfo(launch.getComponent(), 0)
                                            .loadLabel(pm)
                                            .toString();
                        } catch (PackageManager.NameNotFoundException ignored) {
                        }
                    }
                    output.println(
                            "APP\t"
                                    + app.packageName
                                    + "\t"
                                    + encode(label.getBytes("UTF-8"))
                                    + "\t"
                                    + ((app.flags & ApplicationInfo.FLAG_SYSTEM) != 0 ? "1" : "0")
                                    + "\t"
                                    + (app.enabled ? "1" : "0"));
                }
                output.println("END");
            } else if (command.startsWith("ICON\t")) {
                String name = command.substring(5);
                try {
                    ApplicationInfo app =
                            pm.getApplicationInfo(name, PackageManager.GET_DISABLED_COMPONENTS);
                    Intent intent = launcher(pm, name, television);
                    Drawable icon =
                            intent == null ? pm.getApplicationIcon(app) : pm.getActivityIcon(intent);
                    Bitmap image = Bitmap.createBitmap(ICON_SIZE, ICON_SIZE, Bitmap.Config.ARGB_8888);
                    icon.setBounds(0, 0, ICON_SIZE, ICON_SIZE);
                    icon.draw(new Canvas(image));
                    ByteArrayOutputStream bytes = new ByteArrayOutputStream();
                    image.compress(Bitmap.CompressFormat.PNG, 100, bytes);
                    image.recycle();
                    output.println("ICON\t" + encode(bytes.toByteArray()));
                } catch (Exception e) {
                    output.println("ERROR");
                }
            } else if (command.equals("QUIT")) {
                break;
            }
        }
    }
}
