package com.myles.cijian;

public final class DeckVersionTests {
    private static int checks;
    private static void check(boolean condition,String description){
        if(!condition)throw new AssertionError(description);
        checks++;
    }

    public static void main(String[] args){
        String[] releases={"00.02.29","24.02.29","26.11.20","26.12.22","26.12.22_0",
                "26.12.22_1","26.12.22_5","26.12.22_9","26.12.22_10","26.12.22_100",
                "26.12.22_999999999","26.12.23","27.01.01","99.12.31"};
        for(int i=0;i<releases.length;i++){
            check(DeckVersion.valid(releases[i]),"Expected valid release "+releases[i]);
            for(int j=0;j<releases.length;j++){
                check(Integer.signum(DeckVersion.compare(releases[i],releases[j]))==Integer.compare(i,j),
                        "Order of "+releases[i]+" and "+releases[j]);
            }
        }
        check(DeckVersion.compare("26.12.22_000000005","26.12.22_5")==0,"Padded numeric revision");
        String[] invalid={null,"","latest","26.12","26.12.2","2026.12.22","26.12.22_","26.12.22_-3",
                "26.12.22_+1","26.12.22_1_2","26.12.22_1234567890","26.12.22_"+"0".repeat(100000),
                "26.12.22_５","２６.１２.２２","26.12.22\n"," 26.12.22","26.12.22 ","26.12.22_5\u0000",
                "26.12.22/../../x","26.12.22#x","26.12.22?ref=x","26.12.22_5%2F","26-12-22",
                "26.13.01","26.00.01","26.01.00","26.02.29","26.02.29_1","24.02.30","26.04.31_2"};
        for(String tag:invalid){
            check(!DeckVersion.valid(tag),"Unexpected valid version");
            check(DeckVersion.compare(tag,null)==0,"Unknown metadata must be stable");
            check(DeckVersion.compare(tag,"26.11.20")<0&&DeckVersion.compare("26.11.20",tag)>0,
                    "Unknown metadata must not block an available update");
        }
        System.out.println(checks+" deck version checks passed");
    }
}
