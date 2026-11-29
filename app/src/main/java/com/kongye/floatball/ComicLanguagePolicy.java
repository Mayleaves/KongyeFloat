package com.kongye.floatball;

final class ComicLanguagePolicy {
    static int count(String text,String script){return (int)text.codePoints().filter(c->switch(script){
        case "ja"->c>=0x3040&&c<=0x30ff||c>=0xff66&&c<=0xff9f;
        case "ko"->c>=0xac00&&c<=0xd7af||c>=0x1100&&c<=0x11ff||c>=0x3130&&c<=0x318f;
        case "en"->c>='A'&&c<='Z'||c>='a'&&c<='z';
        default->Character.UnicodeScript.of(c)==Character.UnicodeScript.HAN;
    }).count();}
    static String script(String text){
        int letters=(int)text.codePoints().filter(Character::isLetter).count(),ja=count(text,"ja"),ko=count(text,"ko");
        if(ko>=2&&ko*2>=letters)return "ko";
        if(ja>=2&&ja*4>=letters)return "ja";
        if(count(text,"en")>=3&&count(text,"en")*2>=letters)return "en";
        return "";
    }
    /** Latin, Japanese, Korean OCR candidates, in that order. */
    static int choose(String[] text){
        int ko=count(text[2],"ko"),ja=count(text[1],"ja");
        boolean korean="ko".equals(script(text[2])),japanese="ja".equals(script(text[1]));
        if(korean&&(!japanese||ko>=ja))return 2;
        if(japanese)return 1;
        int best=0;for(int i=1;i<text.length;i++)if(count(text[i],"en")>count(text[best],"en")*1.5f)best=i;
        if(count(text[best],"en")>=3)return best;
        return 1;
    }
    static String name(String code){return switch(code){case "ja"->"日语";case "ko"->"韩语";case "en"->"英语";case "zh"->"中文";default->"自动识别";};}
}
