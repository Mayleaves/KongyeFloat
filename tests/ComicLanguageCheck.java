package com.kongye.floatball;
public class ComicLanguageCheck {
    public static void main(String[] args){
        check(ComicLanguagePolicy.choose(new String[]{"WHERE IS MY CREDIT CARD?","WHERE IS MY CARD? ア", "WHERE IS MY CARD? 요"})==0,"English manga despite stray OCR symbols");
        check(ComicLanguagePolicy.choose(new String[]{"ABCD", "カードはどこ？", "A B"})==1,"Japanese manga");
        check(ComicLanguagePolicy.choose(new String[]{"ABC", "アカ", "친구야 어디에 있어?"})==2,"Korean manga");
        check(ComicLanguagePolicy.script("안녕").equals("ko"),"short Korean");
        check(ComicLanguagePolicy.script("はい").equals("ja"),"short Japanese");
        check(ComicLanguagePolicy.script("信用卡").isEmpty(),"Han-only text requires language identification");
        check(ComicLanguagePolicy.choose(new String[]{"","",""})==1,"blank input remains undecided");
        System.out.println("Comic automatic OCR language policy checks passed");
    }
    private static void check(boolean ok,String name){if(!ok)throw new AssertionError(name);}
}
