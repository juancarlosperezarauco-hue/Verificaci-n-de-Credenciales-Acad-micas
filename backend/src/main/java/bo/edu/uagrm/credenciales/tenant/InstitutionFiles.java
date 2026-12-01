package bo.edu.uagrm.credenciales.tenant;

import bo.edu.uagrm.credenciales.credential.PdfSafety;
import bo.edu.uagrm.credenciales.shared.ImageWorkBudget;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.*;
import java.util.*;
import javax.imageio.*;
import org.springframework.stereotype.Component;
import org.springframework.web.multipart.MultipartFile;

/** Decode declared raster formats, bound pixels and create small metadata-free logos. */
@Component
public class InstitutionFiles {
 public record Upload(byte[] bytes,String contentType,String name) {}
 private final PdfSafety pdf;
 private final ImageWorkBudget budget;
 public InstitutionFiles(PdfSafety pdf,ImageWorkBudget budget){this.pdf=pdf;this.budget=budget;}
 public Upload logo(MultipartFile file){return image(file,2*1024*1024,true,true);}
 public Upload evidence(MultipartFile file){
  requireSize(file,10*1024*1024);
  if("application/pdf".equals(file.getContentType())){
   try{byte[] bytes=file.getBytes();pdf.validate(bytes);return new Upload(bytes,"application/pdf",name(file,"pdf"));}
   catch(IOException failure){throw invalid();}
  }
  return image(file,10*1024*1024,false,false);
 }
 private Upload image(MultipartFile file,int maximum,boolean webp,boolean thumbnail){
  requireSize(file,maximum);
  try(var lease=budget.enter();var stream=ImageIO.createImageInputStream(file.getInputStream())){
   if(stream==null)throw invalid();var readers=ImageIO.getImageReaders(stream);if(!readers.hasNext())throw invalid();
   var reader=readers.next();
   try{
    String format=reader.getFormatName().toLowerCase(Locale.ROOT);
    String mime=switch(format){case "png"->"image/png";case "jpg","jpeg"->"image/jpeg";case "webp"->webp?"image/webp":"";default->"";};
    if(mime.isEmpty()||!mime.equals(file.getContentType()))throw invalid();
    reader.setInput(stream,true,true);int width=reader.getWidth(0),height=reader.getHeight(0);
    if(width<1||height<1||width>6000||height>6000||(long)width*height>12000000)throw invalid();
    BufferedImage original=reader.read(0);
    try{
     if(!thumbnail)return new Upload(file.getBytes(),mime,name(file,format.equals("png")?"png":"jpg"));
     double ratio=Math.min(1,512.0/Math.max(width,height));
     var resized=new BufferedImage(Math.max(1,(int)Math.round(width*ratio)),Math.max(1,(int)Math.round(height*ratio)),BufferedImage.TYPE_INT_ARGB);
     try{
      var graphics=resized.createGraphics();
      try{graphics.setRenderingHint(RenderingHints.KEY_INTERPOLATION,RenderingHints.VALUE_INTERPOLATION_BICUBIC);graphics.drawImage(original,0,0,resized.getWidth(),resized.getHeight(),null);}finally{graphics.dispose();}
      var output=new ByteArrayOutputStream();if(!ImageIO.write(resized,"png",output))throw invalid();
      return new Upload(output.toByteArray(),"image/png",name(file,"png"));
     }finally{resized.flush();}
    }finally{original.flush();}
   }finally{reader.dispose();}
  }catch(IOException failure){throw invalid();}
 }
 private void requireSize(MultipartFile file,int maximum){if(file==null||file.isEmpty()||file.getSize()>maximum)throw invalid();}
 private IllegalArgumentException invalid(){return new IllegalArgumentException("El archivo no corresponde a un PDF o imagen permitidos, supera el tamaño máximo o tiene dimensiones excesivas.");}
 private String name(MultipartFile file,String extension){
  String original=Optional.ofNullable(file.getOriginalFilename()).orElse("archivo").replace('\\','/');
  original=original.substring(original.lastIndexOf('/')+1).replaceAll("[\\p{Cntrl}]","");
  int dot=original.lastIndexOf('.');if(dot>=0)original=original.substring(0,dot);
  if(original.isBlank())original="archivo";return original.substring(0,Math.min(original.length(),160))+"."+extension;
 }
}
