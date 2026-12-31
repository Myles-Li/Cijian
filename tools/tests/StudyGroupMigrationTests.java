package com.myles.cijian;

import java.util.*;

/** Fixed slots survive deck changes. Study filters can hide a page without retiring it. */
public final class StudyGroupMigrationTests {
    private static int checks;
    private static void check(boolean value,String description){
        checks++;
        if(!value)throw new AssertionError(description);
    }

    public static void main(String[] args){
        String scope="N5|ALL|all|true|SIZE|2";
        // v3.5 N5 page 132 lost both IDs. The next page lost など, but still has ある.
        String dake="0b4d5b46-2ed7-11ef-a183-99ad05e145f0",yori="0cf8a8b0-2ed7-11ef-a183-99ad05e145f0";
        String nado="0b4f15a8-2ed7-11ef-a183-99ad05e145f0",aru="0b492e0e-2ed7-11ef-a183-99ad05e145f0";
        List<String> old=new ArrayList<>();
        for(int i=0;i<262;i++)old.add("prefix-"+i);
        Set<String> live=new LinkedHashSet<>(old);
        old.addAll(Arrays.asList(dake,yori,nado,aru));live.add(aru);
        String saved=scope+"\n131\n"+String.join("\n",old);
        StudyGroup group=new StudyGroup(live,saved,scope,2);
        group.selectPage(false,live,()->live);
        check(group.page==132&&group.count()==133,"Restore skips missing IDs without renumbering");
        check(group.members(live).equals(List.of(aru))&&group.plan.equals(old),"Next group keeps its own slots");

        // The original page key still selects its own queue. The removed current card is skipped.
        String key=scope+"|page="+group.page;
        Map<String,String> before=new LinkedHashMap<>();before.put(nado,"など");before.put(aru,"ある");
        ShuffleDeck previous=new ShuffleDeck(before,"",key,new Random(7));
        if(!nado.equals(previous.current()))previous.next();
        ShuffleDeck resumed=new ShuffleDeck(Map.of(aru,"ある"),previous.save(),key,new Random(8));
        check(aru.equals(resumed.current())&&aru.equals(resumed.next()),"Shuffle cannot reintroduce a retired ID");
        StudyGroup reloaded=new StudyGroup(live,group.save(),scope,2);
        reloaded.selectPage(false,live,()->{throw new AssertionError("Unneeded lookup on visible page");});
        check(reloaded.save().equals(group.save()),"Reload preserves the effective cursor");
        reloaded.selectPage(true,live,()->live);
        check(reloaded.page==0,"Next wraps at end");

        String band="N1|MID|favorites|true|SIZE|2";
        String prior=band+"\n0\nhidden\nunstarred\nmoved1\nmoved2\nmoved3\nmoved4\na\nb";
        Set<String> available=Set.of("a","b");
        Set<String> inRange=Set.of("hidden","unstarred","a","b");
        StudyGroup favorites=new StudyGroup(available,prior,band,2);
        favorites.selectPage(false,available,()->inRange);
        check(favorites.page==0&&favorites.members(available).isEmpty(),"Hidden favorites leave the page empty");
        favorites.selectPage(true,available,()->inRange);
        check(favorites.page==3,"Manual next skips consecutive level or frequency changes");
        favorites.selectPage(true,available,()->inRange);
        check(favorites.page==0,"Wrapping respects an empty but valid page");
        favorites.selectPage(false,Set.of("unstarred"),()->inRange);
        check(favorites.members(Set.of("unstarred")).equals(List.of("unstarred")),"Restoring a favorite restores its old slot");

        StudyGroup missing=new StudyGroup(Set.of(),prior,band,2);
        missing.selectPage(false,Set.of(),Set::of);
        missing.selectPage(true,Set.of(),Set::of);
        check(missing.save().equals(prior),"A wholly absent range terminates and keeps the saved cursor");
        StudyGroup back=new StudyGroup(available,missing.save(),band,2);
        back.selectPage(false,available,()->available);
        check(back.page==3,"A later release can restore existing slots");
        back.selectPage(true,available,()->available);
        check(back.page==3,"One valid page cycles safely");
        Set<String> expanded=new LinkedHashSet<>(available);expanded.add("new");
        StudyGroup updated=new StudyGroup(expanded,back.save(),band,2);
        updated.selectPage(true,expanded,()->expanded);
        check(updated.page==4&&updated.members(expanded).equals(List.of("new")),"Added words append without filling holes");
        StudyGroup other=new StudyGroup(expanded,updated.save(),"N2|MID|favorites|true|SIZE|2",2);
        check(other.page==0&&other.plan.size()==expanded.size(),"A different level starts its own plan");
        System.out.println("PASS: "+checks+" fixed-group migration checks");
    }
}
