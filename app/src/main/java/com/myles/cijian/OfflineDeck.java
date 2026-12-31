package com.myles.cijian;

import android.content.Context;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.security.spec.X509EncodedKeySpec;
import java.util.Arrays;
import java.util.zip.*;

/** A transferable text-only release. Never open an imported file as a database or extract paths. */
final class OfflineDeck {
    final String tag,commit;
    final byte[] notes;
    private OfflineDeck(String tag,String commit,byte[] notes){
        this.tag=tag;this.commit=commit;this.notes=notes;
    }
    private static byte[] entry(ZipInputStream zip,String name,int limit)throws IOException{
        ZipEntry item=zip.getNextEntry();
        if(item==null||!name.equals(item.getName())||item.isDirectory()||item.getSize()>limit)
            throw new IOException("Invalid vocabulary package");
        byte[] bytes=DeckNetwork.read(zip,limit);
        zip.closeEntry();
        return bytes;
    }
    static OfflineDeck read(Context context,InputStream input)throws Exception{
        if(input==null)throw new IOException("Empty file");
        // Bound both the file and its expanded entries. Require a complete central directory.
        File file=File.createTempFile("cijian-read-",".zip",context.getCacheDir());
        try{
            try(OutputStream out=new FileOutputStream(file)){
                byte[] buffer=new byte[32768];int n,left=DeckNetwork.MAX+1024*1024;
                while((n=input.read(buffer))!=-1){
                    if(n==0||n>left)throw new IOException("Invalid file length");
                    out.write(buffer,0,n);left-=n;
                }
            }
            try(ZipFile central=new ZipFile(file)){
                if(central.size()!=4)throw new IOException("Unexpected package entries");
                for(String name:new String[]{"release.txt","release.sig","LICENSE","notes.csv"})
                    if(central.getEntry(name)==null)throw new IOException("Missing package entry");
            }
            try(ZipInputStream zip=new ZipInputStream(new BufferedInputStream(new FileInputStream(file)));
                InputStream key=context.getAssets().open("deck-signing-public.der");
                InputStream license=context.getAssets().open("eggrolls-LICENSE.txt")){
                byte[] manifest=entry(zip,"release.txt",512),signature=entry(zip,"release.sig",128);
                PublicKey publicKey=KeyFactory.getInstance("EC").generatePublic(new X509EncodedKeySpec(DeckNetwork.read(key,1024)));
                Signature verifier=Signature.getInstance("SHA256withECDSA");
                verifier.initVerify(publicKey);verifier.update(manifest);
                if(!verifier.verify(signature))throw new SignatureException("Invalid vocabulary signature");
                String[] lines=new String(manifest,StandardCharsets.US_ASCII).split("\n",-1);
                if(lines.length!=6||!"CIJIAN-DECK-1".equals(lines[0])||!DeckVersion.valid(lines[1])
                        ||!lines[2].matches("[0-9a-f]{40}")||!lines[5].isEmpty())
                    throw new IOException("Unsupported vocabulary manifest");
                byte[] rights=entry(zip,"LICENSE",128*1024);
                if(!lines[4].equals(DeckNetwork.digest(rights,false))||!Arrays.equals(rights,DeckNetwork.read(license,128*1024)))
                    throw new IOException("Vocabulary terms have changed");
                byte[] data=entry(zip,"notes.csv",DeckNetwork.MAX);
                if(data.length==0||!lines[3].equals(DeckNetwork.digest(data,false))||zip.getNextEntry()!=null)
                    throw new IOException("Unexpected vocabulary content");
                return new OfflineDeck(lines[1],lines[2],data);
            }
        }finally{file.delete();}
    }
}
