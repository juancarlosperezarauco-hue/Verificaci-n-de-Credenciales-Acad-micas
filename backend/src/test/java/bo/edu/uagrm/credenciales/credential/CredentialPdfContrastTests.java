package bo.edu.uagrm.credenciales.credential;

import java.awt.Color;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class CredentialPdfContrastTests {
    @Test void brandTextMeetsMinimumContrastAgainstWhitePaper(){
        for(Color brand:new Color[]{Color.WHITE,Color.YELLOW,Color.CYAN,Color.GREEN,Color.PINK,Color.RED,Color.BLUE,Color.BLACK,Color.decode("#22D3EE"),Color.decode("#A855F7")}){
            Color ink=CredentialPdfService.readableInk(brand);
            double luminance=0.2126*channel(ink.getRed())+0.7152*channel(ink.getGreen())+0.0722*channel(ink.getBlue());
            assertTrue(1.05/(luminance+0.05)>=4.5,brand.toString());
        }
    }
    @Test void AlreadyReadableBrandIsPreserved(){assertEquals(Color.BLUE,CredentialPdfService.readableInk(Color.BLUE));assertEquals(Color.BLACK,CredentialPdfService.readableInk(Color.BLACK));}
    private static double channel(int rgb){double c=rgb/255d;return c<=0.04045?c/12.92:Math.pow((c+0.055)/1.055,2.4);}
}
