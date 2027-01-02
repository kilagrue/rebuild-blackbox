package top.niunaijun.blackbox.core;

import android.app.Activity;
import android.app.ActivityManager;
import android.content.ComponentName;
import android.app.AlertDialog;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.view.*;
import android.widget.*;
import java.util.ArrayList;
import java.util.Collections;
import java.util.concurrent.Executors;
import java.util.concurrent.ExecutorService;
import top.niunaijun.blackbox.BlackBoxCore;

/** Window-local control. No overlay permission or background service. */
public final class TaskBall {
    private static final ExecutorService IO = Executors.newSingleThreadExecutor();
    private static float heightFraction = .62f;
    private static boolean right = true;
    private final Activity host;
    private final FrameLayout decor;
    private final TextView ball;
    private AlertDialog dialog;

    private TaskBall(Activity a, FrameLayout root) {
        host = a;
        decor = root;
        ball = new TextView(a);
        ball.setTag(this);
        ball.setText("◈");
        ball.setTextSize(22);
        ball.setTextColor(0xffffffff);
        ball.setGravity(Gravity.CENTER);
        ball.setContentDescription("黑盒菜单");
        GradientDrawable circle = new GradientDrawable();
        circle.setShape(GradientDrawable.OVAL);
        circle.setColor(0xd5213046);
        circle.setStroke(dp(1), 0xff68ddca);
        ball.setBackground(circle);
        ball.setElevation(dp(12));
        ball.setOnClickListener(v -> menu());
        ball.setOnTouchListener(new View.OnTouchListener() {
            float x, y, left, top;
            boolean moved;
            public boolean onTouch(View v, MotionEvent e) {
                float dx = e.getRawX()-x, dy = e.getRawY()-y;
                switch (e.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        x=e.getRawX(); y=e.getRawY(); left=v.getX(); top=v.getY(); moved=false;
                        return true;
                    case MotionEvent.ACTION_MOVE:
                        if (Math.hypot(dx,dy)>dp(6)) moved=true;
                        if (moved) {
                            v.setX(Math.max(0,Math.min(left+dx,decor.getWidth()-v.getWidth())));
                            v.setY(Math.max(0,Math.min(top+dy,decor.getHeight()-v.getHeight())));
                        }
                        return true;
                    case MotionEvent.ACTION_UP:
                        if (!moved) return v.performClick();
                        right=v.getX()+v.getWidth()/2f>decor.getWidth()/2f;
                        heightFraction=v.getY()/Math.max(1,decor.getHeight());
                        place();
                        return true;
                    default: return true;
                }
            }
        });
        decor.addView(ball, new FrameLayout.LayoutParams(dp(42),dp(42),Gravity.TOP|Gravity.LEFT));
        ball.addOnLayoutChangeListener((v,l,t,r,b,ol,ot,or,ob) -> place());
    }

    private int dp(int n) { return Math.round(n*host.getResources().getDisplayMetrics().density); }
    private void place() {
        ball.setX(right ? decor.getWidth()-dp(48) : dp(6));
        ball.setY(Math.max(dp(32), Math.min(decor.getHeight()-dp(96), decor.getHeight()*heightFraction)));
    }

    public static void attach(Activity a) {
        View root = a.getWindow().getDecorView();
        if (!(root instanceof FrameLayout) || a.isFinishing()) return;
        FrameLayout frame = (FrameLayout)root;
        for (int i=0; i<frame.getChildCount(); ++i)
            if (frame.getChildAt(i).getTag() instanceof TaskBall) return;
        new TaskBall(a,frame);
    }

    public static void detach(Activity a) {
        View root = a.getWindow().getDecorView();
        if (!(root instanceof FrameLayout)) return;
        FrameLayout frame = (FrameLayout)root;
        for (int i=frame.getChildCount()-1; i>=0; --i) {
            Object tag=frame.getChildAt(i).getTag();
            if (tag instanceof TaskBall) {
                TaskBall control=(TaskBall)tag;
                if (control.dialog!=null) control.dialog.dismiss();
                frame.removeViewAt(i);
            }
        }
    }

    private void home() {
        IO.execute(() -> {
            try {
                ActivityManager manager = (ActivityManager) BlackBoxCore.getContext()
                        .getSystemService(Activity.ACTIVITY_SERVICE);
                for (ActivityManager.AppTask task : manager.getAppTasks()) {
                    ActivityManager.RecentTaskInfo entry = task.getTaskInfo();
                    if (entry == null || entry.baseIntent == null) continue;
                    ComponentName component = entry.baseIntent.getComponent();
                    if (component == null || !BlackBoxCore.getHostPkg().equals(component.getPackageName())) continue;
                    String name = component.getClassName();
                    if (name.endsWith(".view.main.MainActivity") || name.endsWith(".view.main.WelcomeActivity")) {
                        if (ball.isAttachedToWindow()) task.moveToFront();
                        return;
                    }
                }
            } catch (RuntimeException ex) {
                LaunchLog.record("Host task unavailable", ex);
            }
            message("黑盒主页任务已关闭，请从桌面打开");
        });
    }

    private void menu() {
        dialog=new AlertDialog.Builder(host).setTitle("黑盒")
                .setItems(new String[]{"多任务","返回黑盒","本次隐藏悬浮球"}, (d,i) -> {
                    if (i==0) tasks();
                    else if (i==1) home();
                    else ball.setVisibility(View.GONE);
                }).show();
    }

    private void message(String text) {
        host.runOnUiThread(() -> {
            if (ball.isAttachedToWindow()) Toast.makeText(host,text,Toast.LENGTH_SHORT).show();
        });
    }

    private void tasks() {
        IO.execute(() -> {
            try {
                ArrayList<Bundle> rows=BlackBoxCore.getBActivityManager().liveTasks().getParcelableArrayList("tasks");
                Collections.sort(rows,(a,b) -> Long.compare(b.getLong("time"),a.getLong("time")));
                host.runOnUiThread(() -> {
                    if (ball.isAttachedToWindow() && !host.isFinishing() && !host.isDestroyed()
                            && (dialog == null || !dialog.isShowing())) show(rows);
                });
            } catch (Exception e) {
                LaunchLog.record("Task list failed",e);
                message("无法读取任务");
            }
        });
    }

    private void show(ArrayList<Bundle> rows) {
        LinearLayout list=new LinearLayout(host);
        list.setOrientation(LinearLayout.VERTICAL);
        ScrollView scroll=new ScrollView(host);
        scroll.addView(list);
        for (Bundle row:rows) {
            int id=row.getInt("id"), user=row.getInt("user");
            String pkg=row.getString("pkg"), page=row.getString("page");
            boolean current=id==host.getTaskId();
            TextView card=new TextView(host);
            card.setTextSize(15);
            card.setTextColor(current ? 0xff83f5df : 0xfff3f6fc);
            card.setText("用户 "+user+"    ·    任务 "+id+"    ·    PID "+row.getInt("pid")
                    +(current ? "    当前" : "")+"\n"+pkg+"\n"+page.substring(page.lastIndexOf('.')+1));
            card.setPadding(dp(16),dp(14),dp(16),dp(14));
            GradientDrawable bg=new GradientDrawable();
            bg.setColor(current ? 0xff164342 : 0xff233148);
            bg.setCornerRadius(dp(14));
            card.setBackground(bg);
            LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);
            lp.setMargins(dp(16),dp(6),dp(16),dp(6));
            list.addView(card,lp);
            card.setOnClickListener(v -> {
                dialog.dismiss();
                if (current) return;
                IO.execute(() -> {
                    try {
                        if (ball.isAttachedToWindow() && !BlackBoxCore.getBActivityManager().bringTask(user,pkg,id))
                            message("任务已不可用，请从黑盒重新打开");
                    } catch (Exception ex) {
                        LaunchLog.record("Switch failed",ex);
                        message("切换失败");
                    }
                });
            });
        }
        AlertDialog.Builder builder=new AlertDialog.Builder(host).setTitle("多任务  ·  "+rows.size())
                .setNegativeButton("关闭",null).setPositiveButton("刷新",(d,i)->tasks());
        if (rows.isEmpty()) builder.setMessage("暂无运行中的分身任务");
        else builder.setView(scroll);
        dialog=builder.show();
    }
}
