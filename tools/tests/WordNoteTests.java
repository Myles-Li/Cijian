package com.myles.cijian;

import static com.myles.cijian.WordNote.Kind.*;

public final class WordNoteTests {
    private static int checked;

    private static void expect(String word,String reading,String note,WordNote.Kind kind){
        if (WordNote.classify(word,reading,note,true)!=kind)
            throw new AssertionError(word+" / "+note+" expected "+kind);
        if (WordNote.classify(word,reading,note,false)!=NONE)
            throw new AssertionError("Hidden answer leaked through note for "+word);
        checked+=2;
    }

    public static void main(String[] args){
        expect("はず","はず","筈",KANJI);
        expect("すいか","すいか","西瓜",KANJI);
        expect("かばん","かばん","鞄",KANJI);
        expect("九","きゅう","く",READING);
        expect("通信販売","つうしんはんばい","通販",SHORT_FORM);
        expect("コマーシャル","commercial","CM",SHORT_FORM);
        expect("届け","とどけ","届",SPELLING);
        expect("セロテープ","cellotape","商標名",NOTE);
        expect("高校","こうこう","「高等学校」の略",NOTE);
        expect("はず","はず","別の説明",NOTE);
        expect("新語","しんご","筈",NOTE);
        expect("微笑む","ほほえむ"," 微笑む ",NONE);
        expect("学校","がっこう","がっこう",NONE);
        expect("学校","がっこう",null,NONE);
        expect("学校","がっこう","  ",NONE);
        System.out.println(checked+" dictionary note checks passed");
    }
}
