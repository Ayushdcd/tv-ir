package com.ayush.tvremote;
public class VoiceCommandTest {
  public static void main(String[] a){
    String[][] t={{"Turn off TV","off",""},{"turn the TV on","on",""},{"switch off the television","off",""},{"volume up 5","volup","5"},{"increase volume by three","volup","3"},
    {"reduce the volume","voldown","1"},{"volume down","voldown","1"},{"mute","mute",""},{"unmute","mute",""},{"sleep timer","sleep",""},{"change source","source",""},
    {"open YouTube","open","youtube"},{"open Jio Hotstar","open","hotstar"},{"search comedy movies in YouTube","search_youtube","comedy movies"},{"search in Hotstar for cricket","search_hotstar","cricket"},
    {"search YouTube for songs","search_youtube","songs"},{"play Malayalam songs","play","malayalam songs"},{"play cartoon on YouTube","play","cartoon"},{"play","resume",""},{"pause","pause",""},
    {"fast forward","forward",""},{"rewind","rewind",""},{"go back","back",""},{"home","home",""},{"exit","exit",""},{"cocomelon","search_youtube","cocomelon"},{"type hello world","type","hello world"},{"Type google.com.","type","google.com"},
    {"open the browser","browser",""},{"go to google.com","url","google.com"},{"search cricket score in browser","search_browser","cricket score"},{"search Kerala news on Google","search_browser","kerala news"},{"google weather today","search_browser","weather today"},{"search google for trains","search_browser","trains"}};
    for(String[] x:t){ String[] r=VoiceCommand.parse(x[0]); if(!r[0].equals(x[1])||!r[1].equals(x[2])) throw new AssertionError(x[0]+" -> "+r[0]+" / "+r[1]); }
    System.out.println("checked "+t.length);
  }
}
