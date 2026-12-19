package com.android.providers.media;
import android.os.Bundle;
import android.content.ContentValues;
import android.net.Uri;
/** Test method shapes only. Not packaged or loaded in the installed app. */
public final class MediaProvider{
    public Bundle call(String s,String a,Bundle b){return null;}
    public boolean onCreate(){return false;}
    public int insertFileIfNecessaryForFuse(String path,int uid){return 0;}
    public int isDirAccessAllowedForFuse(String path,int uid,int mode){return 0;}
    public int deleteFileForFuse(String path,int uid){return 0;}
    public int renameForFuse(String src,String dst,int uid){return 0;}
    private void deleteIfAllowed(Uri u,Bundle b,String p){}
    private void ensureFileColumns(int m,Uri u,Bundle b,ContentValues v,boolean unique,String s){}
}
