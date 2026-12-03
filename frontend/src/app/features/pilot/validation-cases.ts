export type ValidationResult='PENDING'|'PASS'|'FAIL'|'BLOCKED';
export interface ValidationCase {id:string;title:string;expected:string;}
export const VALIDATION_GROUPS:{id:string;title:string;cases:ValidationCase[]}[]=[
  {id:'android',title:'1. APK en teléfono físico',cases:[
    {id:'android-install',title:'Instalar y acceder',expected:'La APK nueva abre y permite ingresar con la cuenta correcta. Anota versión y Android desde Pruebas guiadas de la APK.'},
    {id:'android-camera',title:'Cámara y QR individual',expected:'La cámara lee el QR de un certificado emitido y muestra su institución, titular y estado. Comprueba también el rechazo de un código inexistente.'},
    {id:'android-sharing',title:'Compartir una selección',expected:'Elige dos certificados y abre su QR desde otro dispositivo: aparecen solo esos documentos. Renueva o desactiva el QR y comprueba que el anterior deja de funcionar.'},
    {id:'android-pdf',title:'Guardar y abrir PDF',expected:'El PDF se guarda en la ubicación elegida y se abre completo en el visor del teléfono.'},
    {id:'android-network',title:'Pérdida de conexión y permisos',expected:'Sin conexión aparece un mensaje; al restablecerla puedes reintentar. Si deniegas cámara, puedes introducir el código manualmente.'},
  ]},
  {id:'mail',title:'2. Correo real',cases:[
    {id:'mail-owner',title:'Prueba del remitente',expected:'El titular recibe en su Gmail la prueba con referencia. Aceptación SMTP y recepción en la bandeja se comprueban por separado.'},
    {id:'mail-verification',title:'Verificación de cuenta',expected:'El participante recibe su enlace, confirma su correo y el enlace utilizado deja de servir.'},
    {id:'mail-recovery',title:'Recuperación de contraseña',expected:'El correo llega al participante; puede cambiar su contraseña y las sesiones anteriores quedan invalidadas.'},
  ]},
  {id:'mfa',title:'3. Responsables y recuperación MFA',cases:[
    {id:'mfa-people',title:'Tres personas independientes',expected:'El titular y otros dos responsables tienen cuentas separadas y cada uno activa su propio autenticador. Guarda los respaldos de forma privada.'},
    {id:'mfa-review',title:'Dos revisores distintos del titular',expected:'Ambos comprueban la identidad por el procedimiento acordado y autorizan el caso con su propia cuenta; no se admite autoaprobación ni voto duplicado.'},
    {id:'mfa-complete',title:'Recuperación y respaldos',expected:'El titular confirma su nuevo autenticador y guarda los respaldos. Se invalidan los factores y sesiones anteriores, conservando la auditoría.'},
  ]},
  {id:'institution',title:'4. Piloto institucional',cases:[
    {id:'pilot-global',title:'Identidad global y dos organizaciones',expected:'Una misma cuenta de estudiante se vincula con dos instituciones. Cada una accede únicamente a su ámbito.'},
    {id:'pilot-workflow',title:'Solicitud y aprobación independiente',expected:'El estudiante solicita, recibe una observación, corrige y presenta de nuevo. Revisor y aprobador actúan con permisos separados.'},
    {id:'pilot-issue',title:'Emisión, corrección y revocación',expected:'Se emite una sola credencial por operación. El reemplazo conserva el original y la revocación se refleja en la consulta pública.'},
    {id:'pilot-privacy',title:'Consentimiento y aislamiento',expected:'Retirar una autorización impide el acceso institucional correspondiente y conserva el expediente del estudiante. Otra cuenta no puede descargar sus documentos privados.'},
  ]},
  {id:'certificate',title:'5. Certificados definitivos',cases:[
    {id:'pdf-brand',title:'Nombre y logo institucionales',expected:'La institución responsable confirma el nombre legal y el logo autorizado. Una muestra ficticia no representa aprobación de la UAGRM.'},
    {id:'pdf-content',title:'Textos, firmante y cargo',expected:'Se revisan los cinco tipos de documento, el nombre de quien firma y su cargo real, sin inventar acreditaciones.'},
    {id:'pdf-layout',title:'Distribución y lectura',expected:'La vista previa muestra nombres extensos, tildes y fechas completos en una página, con contraste y márgenes legibles.'},
    {id:'pdf-verification',title:'QR, archivo y firma',expected:'El QR de un documento emitido resuelve su registro. El PDF original coincide; uno alterado no. Una firma de prueba permanece identificada como tal.'},
  ]},
];
export function validationReport(results:Record<string,ValidationResult>,context:'REHEARSAL'|'PILOT',startedAt:string){
  const items=VALIDATION_GROUPS.flatMap(group=>group.cases.map(c=>({id:c.id,result:['PENDING','PASS','FAIL','BLOCKED'].includes(results[c.id])?results[c.id]:'PENDING',source:'USER_REPORTED'})));
  return {kind:'academic-pilot-validation',schemaVersion:1,source:'USER_REPORTED',context,startedAt,exportedAt:new Date().toISOString(),institutionalAcceptance:'NOT_RECORDED',allCasesReportedPassed:items.every(c=>c.result==='PASS'),items};
}
