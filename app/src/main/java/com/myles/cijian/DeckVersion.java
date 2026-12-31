package com.myles.cijian;

import java.time.DateTimeException;
import java.time.LocalDate;
import java.util.regex.Pattern;

/** egg rolls release dates (2000–2099), optionally followed by a numeric revision. */
final class DeckVersion {
    private static final Pattern TAG=Pattern.compile("[0-9]{2}\\.[0-9]{2}\\.[0-9]{2}(?:_[0-9]{1,9})?");
    private DeckVersion(){}

    static boolean valid(String tag){
        if(tag==null||tag.length()>18||!TAG.matcher(tag).matches())return false;
        try{
            LocalDate.of(2000+Integer.parseInt(tag.substring(0,2)),
                    Integer.parseInt(tag.substring(3,5)),Integer.parseInt(tag.substring(6,8)));
            return true;
        }catch(DateTimeException invalid){return false;}
    }

    private static int revision(String tag){
        return tag.length()==8?-1:Integer.parseInt(tag.substring(9));
    }

    /** Unknown versions sort below all recognized releases, never above a real date. */
    static int compare(String a,String b){
        boolean left=valid(a),right=valid(b);
        if(!left||!right)return Boolean.compare(left,right);
        int day=a.substring(0,8).compareTo(b.substring(0,8));
        return day!=0?day:Integer.compare(revision(a),revision(b));
    }
}
