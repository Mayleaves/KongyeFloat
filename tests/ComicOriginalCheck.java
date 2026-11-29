package com.kongye.floatball;
public class ComicOriginalCheck {
    public static void main(String[] args){
        ComicOriginalState state=new ComicOriginalState();check(!state.original(),"default translation");
        state.peek(true);check(state.original()&&!state.locked(),"hold reveals original without locking");
        state.peek(false);check(!state.original(),"release restores translation");
        state.toggle();state.peek(true);state.peek(false);check(state.original()&&state.locked(),"release preserves hidden lock");
        state.peek(true);state.toggle();check(state.original()&&!state.locked(),"held original overrides unlocked state");
        state.peek(false);check(!state.original(),"release follows new lock");
        state.toggle();state.peek(true);state.reset();check(!state.original()&&!state.locked()&&!state.peeking(),"new session clears both states");
        System.out.println("Original hold/release/lock/reset checks passed");
    }
    private static void check(boolean ok,String name){if(!ok)throw new AssertionError(name);}
}
