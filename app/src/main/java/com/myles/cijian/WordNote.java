package com.myles.cijian;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;

/**
 * Only label reviewed headword/note pairs in the bundled egg rolls deck.
 * New text remains a general note. A kanji-only note can also mean 商標名 or 通販.
 * Data attribution and licensing: see THIRD_PARTY_NOTICES.md.
 */
final class WordNote {
    private WordNote() {}

    enum Kind { NONE, KANJI, SPELLING, READING, SHORT_FORM, NOTE }

    private static final Set<String> KANJI = new HashSet<>(Arrays.asList(
            "いのしし:猪", "じゅうたん:絨毯", "とげとげ:刺々", "なにぶん:何分", "にわか:俄", "ふつふつ:沸々",
            "あいつ:彼奴", "あいにく:生憎", "あくび:欠伸", "あさって:明後日", "いたずら:悪戯", "いちいち:一々", "いちご:苺", "いったん:一旦",
            "いっぱい:一杯", "いつ:何時", "いびき:鼾", "いびつ:歪", "いまいち:今一", "いやいや:嫌々", "いろいろ:色々", "いわゆる:所謂", "うがい:嗽",
            "うち:家", "うどん:饂飩", "うやむや:有耶無耶", "おおかみ:狼", "おととい:一昨日", "おととし:一昨年", "かい:甲斐", "かす:滓",
            "かなた:彼方", "かばん:鞄", "かび:黴", "きゅうり:胡瓜", "くぎ:釘", "くじ:籤", "くず:屑", "けが:怪我", "こしょう:胡椒",
            "ことわざ:諺", "こまめ:小忠実", "さじ:匙", "さすが:流石", "さっき:先", "さほど:然程", "さまざま:様々", "さわら:鰆", "しいたけ:椎茸",
            "しゃっくり:吃逆", "しゃれ:洒落", "しらじら:白々", "しわ:皺", "すいか:西瓜", "せいぜい:精々", "せっかく:折角", "せみ:蟬", "ぜひ:是非",
            "そば:側", "そもそも:抑", "たいてい:大抵", "たくさん:沢山", "たとえ:仮令", "たぶん:多分", "ため:為", "たんす:簞笥", "たんぽぽ:蒲公英",
            "だいぶ:大分", "だめ:駄目", "ちょうど:丁度", "つくづく:熟々", "つぼ:壺", "てっぺん:天辺", "でたらめ:出鱈目", "とうとう:到頭",
            "とっさ:咄嗟", "なお:尚", "なおさら:尚更", "なかなか:中々", "なす:茄子", "なぜ:何故", "など:等", "にんじん:人参", "ねじ:螺子",
            "ねずみ:鼠", "のこぎり:鋸", "のち:後", "のどか:長閑", "のり:糊", "はさみ:鋏", "はず:筈", "はつらつ:溌剌", "ばか:馬鹿", "ばね:発条",
            "ばら:薔薇", "ひだ:襞", "ひまわり:向日葵", "ひよこ:雛", "ぶどう:葡萄", "ぶらんこ:鞦韆", "ほうき:箒", "ほぼ:略", "ぼろくそ:襤褸糞",
            "まぐろ:鮪", "また:又", "まちまち:区々", "まんざら:満更", "まんじゅう:饅頭", "みかん:蜜柑", "みそ:味噌", "むろん:無論", "めど:目処",
            "もともと:元々", "もはや:最早", "もろもろ:諸々", "やぎ:山羊", "やたら:矢鱈", "やつ:奴", "やや:稍", "ゆうべ:昨夜", "ゆかり:縁",
            "よそ:余所", "よだれ:涎", "よほど:余程", "りんご:林檎", "れんが:煉瓦", "わさび:山葵", "わざわざ:態々", "イルカ:海豚", "チャーハン:炒飯",
            "フクロウ:梟", "ラーメン:拉麺"));
    private static final Set<String> SPELLINGS = new HashSet<>(Arrays.asList(
            "人となり:為人", "欠けら:欠片", "淡泊:淡白", "相席:合席", "道しるべ:道標", "阻害:阻碍",
            "こがね色:黄金色", "ただ今:只今", "たんぱく質:蛋白質", "ぬるま湯:微温湯", "ほうれん草:菠薐草", "みそ汁:味噌汁", "よそ見:余所見", "交代:交替",
            "仕草:仕種", "他人事:人事", "付加:附加", "何とぞ:何卒", "先ほど:先程", "共生:共棲", "十分:充分", "台詞:科白", "大げさ:大袈裟",
            "大ざっぱ:大雑把", "天ぷら:天麩羅", "太もも:太股", "子細:仔細", "届け:届", "山ほど:山程", "幸運:好運", "建て前:建前", "後ほど:後程",
            "情勢:状勢", "惣菜:総菜", "手はず:手筈", "日なた:日向", "日にち:日日", "気まま:気儘", "無理やり:無理矢理", "生息:棲息", "田んぼ:田圃",
            "疑似:擬似", "紙くず:紙屑", "羽:羽根", "花びら:花弁", "補塡:補填", "見どころ:見所", "道のり:道程", "錬磨:練磨", "長ねぎ:長葱",
            "随所:随処", "類い:類"));

    static Kind classify(String word, String reading, String note, boolean revealed) {
        if (!revealed || note == null) return Kind.NONE;
        String text = note.trim();
        if (text.isEmpty() || text.equals(word) || text.equals(reading)) return Kind.NONE;
        // A separator inside user-provided text must not form a reviewed pair.
        if (word == null || word.indexOf(':') >= 0 || text.indexOf(':') >= 0) return Kind.NOTE;
        String pair = word + ":" + text;
        if (KANJI.contains(pair)) return Kind.KANJI;
        if (SPELLINGS.contains(pair)) return Kind.SPELLING;
        if (pair.equals("九:く")) return Kind.READING;
        switch (pair) {
            case "各駅停車:各停":
            case "通信販売:通販":
            case "紫外線:UV":
            case "コマーシャル:CM":
            case "ホームページ:HP":
                return Kind.SHORT_FORM;
            default:
                return Kind.NOTE;
        }
    }
}
