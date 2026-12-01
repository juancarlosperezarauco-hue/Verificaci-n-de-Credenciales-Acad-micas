package bo.edu.uagrm.credenciales.security;

import jakarta.servlet.*;
import jakarta.servlet.http.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import org.springframework.web.filter.OncePerRequestFilter;

/** Bound JSON before parsing, including chunked requests. Multipart keeps its own limits. */
public final class JsonBodyLimitFilter extends OncePerRequestFilter {
    public static final int MAX_BYTES=128*1024;
    @Override protected void doFilterInternal(HttpServletRequest request,HttpServletResponse response,FilterChain chain)throws IOException,ServletException {
        String type=request.getContentType();type=type==null?"":type.split(";",2)[0].strip().toLowerCase(Locale.ROOT);
        if(!(type.equals("application/json")||type.endsWith("+json"))){chain.doFilter(request,response);return;}
        if(request.getContentLengthLong()>MAX_BYTES){deny(response);return;}
        byte[] bytes=request.getInputStream().readNBytes(MAX_BYTES+1);
        if(bytes.length>MAX_BYTES){deny(response);return;}
        chain.doFilter(new HttpServletRequestWrapper(request){
            @Override public int getContentLength(){return bytes.length;}
            @Override public long getContentLengthLong(){return bytes.length;}
            @Override public ServletInputStream getInputStream(){
                var input=new ByteArrayInputStream(bytes);
                return new ServletInputStream(){
                    public int read(){return input.read();}
                    public int read(byte[] buffer,int offset,int length){return input.read(buffer,offset,length);}
                    public boolean isFinished(){return input.available()==0;}
                    public boolean isReady(){return true;}
                    public void setReadListener(ReadListener listener){throw new UnsupportedOperationException();}
                };
            }
            @Override public BufferedReader getReader(){return new BufferedReader(new InputStreamReader(getInputStream(),StandardCharsets.UTF_8));}
        },response);
    }
    private void deny(HttpServletResponse response)throws IOException {
        response.setStatus(413);response.setHeader("Cache-Control","no-store");response.setContentType("application/json;charset=UTF-8");
        response.getWriter().write("{\"message\":\"La solicitud JSON supera el tamaño permitido.\"}");
    }
}
