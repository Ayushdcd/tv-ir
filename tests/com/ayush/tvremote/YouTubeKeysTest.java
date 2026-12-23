package com.ayush.tvremote;
import java.util.Random;
public class YouTubeKeysTest {
  static final String[] G={"abcdefg<","hijklmn&","opqrstu@","vwxyz-'"};
  static int r,c,b; static StringBuilder o; static boolean searched; static Random rnd=new Random(1);
  static void press(int k){
    if(r==4){
      if(k==YouTubeKeys.RIGHT) b=Math.min(2,b+1);
      else if(k==YouTubeKeys.LEFT){ if(--b<0) throw new Error("left of SPACE"); }
      // coming up may land on ANY key above the button
      else if(k==YouTubeKeys.UP){ r=3; c=b==0?rnd.nextInt(2):b==1?2+rnd.nextInt(3):5+rnd.nextInt(2); }
      else if(k==YouTubeKeys.OK){ if(b==0)o.append(' '); else if(b==1)o.setLength(0); else searched=true; }
    } else if(k==YouTubeKeys.UP) r=Math.max(0,r-1);
    else if(k==YouTubeKeys.DOWN){ if(++r==4) b=c<2?0:c<5?1:2; else c=Math.min(c,G[r].length()-1); }
    else if(k==YouTubeKeys.LEFT){ if(--c<0) throw new Error("left of keyboard"); }
    else if(k==YouTubeKeys.RIGHT) c=Math.min(G[r].length()-1,c+1);
    else o.append(G[r].charAt(c));
  }
  static int run(String t,boolean s,char start,int sr,int sc){
    r=sr;c=sc;b=sc; o=new StringBuilder(start==0?"junk":""); searched=false;
    java.util.List<Integer> p=YouTubeKeys.plan(t,s,start);
    for(int k:p) press(k);
    if(!o.toString().equals(t)||searched!=s) throw new Error(t+" from "+sr+","+sc+" -> "+o);
    return p.size();
  }
  public static void main(String[] a){
    int n=0;
    for(int rep=0;rep<50;rep++) for(String t:new String[]{"cartoon","comedy movies","a z","zzz '- q","christmas song"}) for(boolean s:new boolean[]{true,false}){
      for(int y=0;y<4;y++) for(int x=0;x<G[y].length();x++){ run(t,s,(char)0,y,x); n++;
        if("<&@".indexOf(G[y].charAt(x))<0){ run(t,s,G[y].charAt(x),y,x); n++; } }
      for(int x=0;x<3;x++){ run(t,s,(char)0,4,x); n++; }
    }
    System.out.println("all "+n+" runs ok; cartoon from Q = "+run("cartoon",true,(char)0,2,2)+" presses, known start = "+run("cartoon",true,'q',2,2));
  }
}
