package com.kongye.floatball;

/** A temporary hold never changes the user's locked original/translation choice. */
final class ComicOriginalState {
    private boolean locked,peeking;
    boolean original(){return locked||peeking;}
    boolean locked(){return locked;}
    boolean peeking(){return peeking;}
    void peek(boolean value){peeking=value;}
    void toggle(){locked=!locked;}
    void reset(){locked=false;peeking=false;}
}
