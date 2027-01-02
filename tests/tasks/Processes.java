import java.util.*;

class Processes {
    static class ProcessRecord {
        int pid,userId,buid;
        String processName,pkg;
        boolean killed;
        ProcessRecord bActivityThread=this;
        ProcessRecord asBinder() { return this; }
        boolean isBinderAlive() { return !killed; }
        String getPackageName() { return pkg; }
        void kill() { killed=true; }
    }
    Object mProcessLock=new Object();
    List<ProcessRecord> mPidsSelfLocked=new ArrayList<>();
    Map<Integer,Map<String,ProcessRecord>> mProcessMap=new HashMap<>();
    ProcessRecord findProcessByPid(int pid) {
        for (ProcessRecord p:mPidsSelfLocked) if (p.pid==pid) return p;
        return null;
    }
    ProcessRecord add(int user,int pid,String pkg) {
        ProcessRecord p=new ProcessRecord();
        p.pid=pid;
        p.userId=p.buid=user;
        p.processName=pkg+pid;
        p.pkg=pkg;
        mPidsSelfLocked.add(p);
        mProcessMap.computeIfAbsent(user,k->new HashMap<>()).put(p.processName,p);
        return p;
    }
    public static void main(String[] args) {
        Processes x=new Processes();
        ProcessRecord a=x.add(0,11,"A"), child=x.add(0,12,"A");
        ProcessRecord other=x.add(1,13,"A"), shared=x.add(0,14,"B");
        assert !x.stopInstance(1,"A",11);
        assert !x.stopInstance(0,"B",11);
        assert !x.stopInstance(0,"A",99);
        assert !a.killed && !child.killed;
        assert x.stopInstance(0,"A",11);
        assert a.killed && child.killed;
        assert !other.killed && !shared.killed;
        assert !x.stopInstance(0,"A",11);
        System.out.println("Instance stop, sibling process, shared UID and other user checks passed");
    }
}
