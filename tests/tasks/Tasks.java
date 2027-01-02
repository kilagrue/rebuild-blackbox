import java.util.*;

class Binder {
    static long clearCallingIdentity() { return 1; }
    static void restoreCallingIdentity(long token) { assert token == 1; }
}
class LaunchLog { static void record(String s, Throwable... t) {} }
class Intent {
    String action;
    String getAction() { return action; }
}
class ActivityManager {
    List<AppTask> items = new ArrayList<>();
    List<AppTask> getAppTasks() { return items; }
    static class RecentTaskInfo { int id; Intent baseIntent = new Intent(); }
    static class AppTask {
        RecentTaskInfo info = new RecentTaskInfo();
        RecentTaskInfo getTaskInfo() { return info; }
        boolean moved;
        boolean removed;
        void finishAndRemoveTask() { removed=true; }
        void moveToFront() { moved=true; }
    }
}
class Bundle extends HashMap<String,Object> {
    void putInt(String k,int i) { put(k,i); }
    void putLong(String k,long v) { put(k,v); }
    void putString(String k,String v) { put(k,v); }
}
class ProcessRecord {
    int pid;
    ProcessRecord bActivityThread=this;
    boolean alive=true;
    ProcessRecord asBinder() { return this; }
    boolean isBinderAlive() { return alive; }
}
class ActivityRecord {
    ActivityRecord info=this;
    String name="Page",packageName;
    boolean finished;
    ProcessRecord processRecord=new ProcessRecord();
}
class Tasks {
    Map<Integer,TaskRecord> mTasks=new LinkedHashMap<>();
    ActivityManager mAms=new ActivityManager();
    ActivityManager.AppTask add(int user,int id,String pkg) {
        TaskRecord task=new TaskRecord(id,user,"shared");
        task.lastResume=id;
        task.owner=pkg;
        ActivityRecord r=new ActivityRecord();
        r.packageName=pkg;
        task.addTopActivity(r);
        mTasks.put(id,task);
        ActivityManager.AppTask a=new ActivityManager.AppTask();
        a.info.id=id;
        a.info.baseIntent.action="blackbox.task."+user+"."+pkg;
        mAms.items.add(a);
        return a;
    }
    public static void main(String[] args) {
        Tasks x=new Tasks();
        ActivityManager.AppTask first=x.add(0,11,"A");
        ActivityManager.AppTask second=x.add(1,12,"A");
        x.add(0,13,"B");
        assert !x.restore(0,"A",12);
        assert !x.restore(0,"B",11);
        assert x.restore(0,"A",-1) && first.moved && !second.moved;
        assert x.restore(1,"A",12) && second.moved;
        x.mAms.items.remove(first);
        assert !x.restore(0,"A",11);
        List<Bundle> rows=new ArrayList<>();
        x.snapshot(rows);
        assert rows.size()==2 && x.mTasks.containsKey(11);
        ActivityManager.AppTask third=x.add(1,14,"A");
        assert !x.closeTask(0,"A",14,0);
        assert !x.closeTask(1,"A",14,55);
        assert !x.closeTask(1,"B",14,0);
        assert !third.removed;
        assert x.closeTask(1,"A",14,0) && third.removed;
        assert !second.removed && !first.removed;
        x.mAms.items.add(first);
        second.info.baseIntent.action="blackbox.task.0.A";
        assert !x.restore(1,"A",12);
        assert !x.closeTask(1,"A",12,0);
        x.mTasks.get(12).activities.get(0).processRecord.alive=false;
        x.mTasks.get(13).activities.get(0).finished=true;
        rows.clear();
        x.snapshot(rows);
        assert rows.size()==1 && rows.get(0).get("id").equals(11);
        assert !x.mTasks.containsKey(12);
        System.out.println("Task selection, user isolation, partial results, stale IDs and death passed");
    }
}
