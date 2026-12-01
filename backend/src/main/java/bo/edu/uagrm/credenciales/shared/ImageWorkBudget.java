package bo.edu.uagrm.credenciales.shared;
import java.util.concurrent.Semaphore;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

/** Keep peak raster allocations bounded across identity and institution uploads. */
@Component
public class ImageWorkBudget {
 private final Semaphore permit=new Semaphore(1);
 public interface Lease extends AutoCloseable { @Override void close(); }
 public Lease enter(){
  if(!permit.tryAcquire())throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS);
  return permit::release;
 }
}
