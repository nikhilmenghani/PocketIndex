package dev.pocketindex;

import android.graphics.*;
import android.graphics.pdf.PdfRenderer;
import android.os.ParcelFileDescriptor;
import android.system.Os;
import java.io.*;
import java.util.*;
import com.google.android.gms.tasks.Tasks;
import com.google.mlkit.vision.common.InputImage;
import com.google.mlkit.vision.text.*;
import com.google.mlkit.vision.text.latin.TextRecognizerOptions;

final class Reader implements AutoCloseable {
    private PdfRenderer pdf;
    private byte[] image;
    Reader(byte[] bytes)throws Exception{
        if(bytes.length>=4&&new String(bytes,0,4,"US-ASCII").equals("%PDF")){
            FileDescriptor fd=Os.memfd_create("preview",0);
            try{
                for(int n=0;n<bytes.length;)n+=Os.write(fd,bytes,n,bytes.length-n);
                Os.lseek(fd,0,0);
                pdf=new PdfRenderer(ParcelFileDescriptor.dup(fd));
            }finally{Os.close(fd);}
        }else image=bytes;
    }
    int count(){return pdf==null?1:pdf.getPageCount();}
    Bitmap page(int i)throws Exception{
        if(pdf==null){
            ImageDecoder.Source s=ImageDecoder.createSource(java.nio.ByteBuffer.wrap(image));
            return ImageDecoder.decodeBitmap(s,(decoder,info,src)->{
                decoder.setAllocator(ImageDecoder.ALLOCATOR_SOFTWARE);
                decoder.setTargetSampleSize(Math.max(1,(Math.max(info.getSize().getWidth(),info.getSize().getHeight())+2199)/2200));
            });
        }
        try(PdfRenderer.Page p=pdf.openPage(i)){
            float scale=2000f/Math.max(p.getWidth(),p.getHeight());
            Bitmap b=Bitmap.createBitmap(Math.max(1,(int)(p.getWidth()*scale)),Math.max(1,(int)(p.getHeight()*scale)),Bitmap.Config.ARGB_8888);
            b.eraseColor(Color.WHITE);p.render(b,null,null,PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY);
            return b;
        }
    }
    String scan()throws Exception{
        TextRecognizer engine=TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS);
        try{
            StringBuilder text=new StringBuilder();
            for(int i=0;i<Math.min(5,count())&&text.length()<24000;i++){
                if(Thread.currentThread().isInterrupted())throw new InterruptedException();
                Bitmap b=page(i);
                text.append(Tasks.await(engine.process(InputImage.fromBitmap(b,0))).getText()).append("\n");
                b.recycle();
            }
            return text.toString().trim();
        }finally{engine.close();}
    }
    public void close(){if(pdf!=null)pdf.close();}
}
