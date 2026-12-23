package com.ayush.tvremote;
public class VoiceCommandTest {
  public static void main(String[] a){
    String[][] t={{"Turn off TV","off",""},{"turn the TV on","on",""},{"switch off the television","off",""},{"volume up 5","volup","5"},{"increase volume by three","volup","3"},
    {"reduce the volume","voldown","1"},{"volume down","voldown","1"},{"mute","mute",""},{"unmute","mute",""},{"sleep timer","sleep",""},{"change source","source",""},
    {"open YouTube","open","youtube"},{"open Jio Hotstar","open","hotstar"},{"search comedy movies in YouTube","search_youtube","comedy movies"},{"search in Hotstar for cricket","search_hotstar","cricket"},
    {"search YouTube for songs","search_youtube","songs"},{"play Malayalam songs","play","malayalam songs"},{"play cartoon on YouTube","play","cartoon"},{"play","resume",""},{"pause","pause",""},
    {"fast forward","forward",""},{"rewind","rewind",""},{"go back","back",""},{"home","home",""},{"exit","exit",""},{"cocomelon","search_youtube","cocomelon"},{"type hello world","type","hello world"},{"Type google.com.","type","google.com"},
    {"open the browser","browser",""},{"go to google.com","url","google.com"},{"search cricket score in browser","search_browser","cricket score"},{"search Kerala news on Google","search_browser","kerala news"},{"google weather today","search_browser","weather today"},{"search google for trains","search_browser","trains"},{"volume up 40","volup","25"},{"channel 12","channel","12"},{"go to channel 305","channel","305"},{"ചാനൽ 7","channel","7"},{"hdmi 2","hdmi","2"},{"switch to HDMI","hdmi","1"},
    {"close app","close",""},{"close this app","close",""},{"close YouTube","close","youtube"},{"exit Netflix app","close","netflix"},{"exit","exit",""},{"open Netflix","open","netflix"},
    {"open Prime Video","open","prime video"},{"turn up the volume","volup","1"},{"louder","volup","1"},{"turn the volume down","voldown","1"},
    {"ടിവി ഓഫ് ചെയ്യുക","off",""},{"ടിവി ഓൺ ആക്കുക","on",""},{"ശബ്ദം കൂട്ടുക","volup","1"},{"വോളിയം അഞ്ച് കൂട്ട്","volup","5"},{"ശബ്ദം കുറയ്ക്കുക","voldown","1"},
    {"മ്യൂട്ട് ചെയ്യുക","mute",""},{"യൂട്യൂബ് തുറക്കുക","open","youtube"},{"നെറ്റ്ഫ്ലിക്സ് ഓപ്പൺ ചെയ്യൂ","open","netflix"},{"യൂട്യൂബ് ക്ലോസ് ചെയ്യുക","close","youtube"},
    {"ആപ്പ് അടയ്ക്കുക","close",""},{"നിർത്തുക","pause",""},{"പുതിയ മലയാളം പാട്ടുകൾ","play","പുതിയ മലയാളം പാട്ടുകൾ"}};
    for(String[] x:t){ String[] r=VoiceCommand.parse(x[0]); if(!r[0].equals(x[1])||!r[1].equals(x[2])) throw new AssertionError(x[0]+" -> "+r[0]+" / "+r[1]); }
    System.out.println("checked "+t.length);
  }
}
