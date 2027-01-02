package top.niunaijun.blackbox.core;

import android.app.Activity;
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
    private final BallPosition pos=new BallPosition();
    private int revision;
    private boolean touching;
    private final Activity host;
    private final FrameLayout decor;
    private final TextView ball;
    private AlertDialog dialog;

    private TaskBall(Activity a, FrameLayout root) {
        host = a;
        decor = root;
        ball = new TextView(a);
        ball.setTag(this);
        ball.setTextSize(22);
        ball.setTextColor(0xffffffff);
        ball.setGravity(Gravity.CENTER);
        ball.setElevation(dp(12));
        ball.setVisibility(View.INVISIBLE);
        ball.setOnClickListener(v -> { if (!pos.hidden) menu(); });
        ball.setOnTouchListener(new View.OnTouchListener() {
            float x, y, left, top;
            boolean moved;
            public boolean onTouch(View v, MotionEvent e) {
                float dx=e.getRawX()-x, dy=e.getRawY()-y;
                switch (e.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        touching=true;
                        x=e.getRawX(); y=e.getRawY(); left=v.getX(); top=v.getY(); moved=false;
                        break;
                    case MotionEvent.ACTION_MOVE:
                        if (pos.hidden || !touching) break;
                        if (Math.hypot(dx,dy)>dp(6)) moved=true;
                        if (moved) {
                            v.setX(Math.max(0,Math.min(left+dx,decor.getWidth()-v.getWidth())));
                            v.setY(Math.max(0,Math.min(top+dy,decor.getHeight()-v.getHeight())));
                        }
                        break;
                    case MotionEvent.ACTION_UP:
                        if (!touching) break;
                        touching=false;
                        if (pos.hidden) {
                            if (pos.wake(dx,dy,dp(28))) hide(false);
                        } else if (!moved) {
                            v.performClick();
                        } else {
                            pos.right=v.getX()+v.getWidth()/2f>decor.getWidth()/2f;
                            pos.fraction=v.getY()/Math.max(1,decor.getHeight());
                            boolean edge=pos.right ? v.getX()+v.getWidth()>=decor.getWidth()-1 : v.getX()<=1;
                            hide(edge);
                        }
                        break;
                    case MotionEvent.ACTION_CANCEL:
                        touching=false;
                        place();
                        break;
                }
                return true;
            }
        });
        decor.addView(ball,new FrameLayout.LayoutParams(dp(42),dp(42),Gravity.TOP|Gravity.LEFT));
        decor.addOnLayoutChangeListener(layout);
        decor.getViewTreeObserver().addOnWindowFocusChangeListener(focus);
        sync(false);
    }

    private int dp(int n) { return Math.round(n*host.getResources().getDisplayMetrics().density); }
    private final View.OnLayoutChangeListener layout=(v,l,t,r,b,ol,ot,or,ob) -> place();
    private final ViewTreeObserver.OnWindowFocusChangeListener focus=focused -> {
        if (focused) sync(false);
    };

    private void hide(boolean hidden) {
        pos.hidden=hidden;
        render();
        sync(true);
    }

    private void sync(boolean save) {
        int version=++revision;
        int value=save ? pos.encode() : -1;
        IO.execute(() -> {
            int stored;
            try {
                stored=BlackBoxCore.getBActivityManager().ballPosition(value);
            } catch (Exception e) {
                LaunchLog.record("Ball state unavailable",e);
                stored=-1;
            }
            final int result=stored;
            if (!save) host.runOnUiThread(() -> {
                if (version!=revision || touching || ball.getParent()!=decor) return;
                pos.read(result);
                render();
            });
        });
    }

    private void render() {
        GradientDrawable shape=new GradientDrawable();
        int width=dp(pos.hidden ? 20 : 42);
        FrameLayout.LayoutParams params=(FrameLayout.LayoutParams)ball.getLayoutParams();
        params.width=width;
        ball.setLayoutParams(params);
        ball.setClickable(!pos.hidden);
        ball.setFocusable(!pos.hidden);
        ball.setText(pos.hidden ? "" : "◈");
        ball.setContentDescription(pos.hidden ? "向内滑动唤醒黑盒菜单" : "黑盒菜单");
        if (pos.hidden) {
            shape.setCornerRadius(dp(2));
            shape.setColor(0x8054afa4);
            int gap=width-dp(3);
            ball.setBackground(new android.graphics.drawable.InsetDrawable(shape,
                    pos.right ? gap : 0,dp(6),pos.right ? 0 : gap,dp(6)));
        } else {
            shape.setShape(GradientDrawable.OVAL);
            shape.setColor(0xd5213046);
            shape.setStroke(dp(1),0xff68ddca);
            ball.setBackground(shape);
        }
        ball.setVisibility(View.VISIBLE);
        // Bcore compiles against API 28. Exclude only the wake strip on Android 10+.
        if (android.os.Build.VERSION.SDK_INT>=29) {
            try {
                java.util.List<android.graphics.Rect> area=pos.hidden
                        ? Collections.singletonList(new android.graphics.Rect(0,0,width,dp(42)))
                        : Collections.emptyList();
                View.class.getMethod("setSystemGestureExclusionRects",java.util.List.class).invoke(ball,area);
            } catch (ReflectiveOperationException ignored) {}
        }
        place();
    }

    private void place() {
        if (touching) return;
        ball.setX(pos.right ? decor.getWidth()-dp(pos.hidden ? 20 : 48) : dp(pos.hidden ? 0 : 6));
        ball.setY(Math.max(dp(32), Math.min(decor.getHeight()-dp(96), decor.getHeight()*pos.fraction)));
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
                frame.removeOnLayoutChangeListener(control.layout);
                frame.getViewTreeObserver().removeOnWindowFocusChangeListener(control.focus);
                frame.removeViewAt(i);
            }
        }
    }

    private void home() {
        if (host.getClass().getName().equals("top.niunaijun.blackboxa.view.main.MainActivity")) return;
        IO.execute(() -> {
            try {
                BlackBoxCore.getBActivityManager().openHostHome();
            } catch (Exception e) {
                LaunchLog.record("Host home failed",e);
                message("返回黑盒失败，请查看启动日志");
            }
        });
    }

    private void menu() {
        dialog=new AlertDialog.Builder(host).setTitle("黑盒")
                .setItems(new String[]{"多任务","返回黑盒","贴边隐藏"}, (d,i) -> {
                    if (i==0) tasks();
                    else if (i==1) home();
                    else hide(true);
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
