# Emisión institucional simplificada

La actividad académica y el tipo de documento se definen primero. Se admiten curso, taller, capacitación, seminario, conferencia, congreso, jornada académica, diplomado, webinar y otro. Los estudiantes se vinculan con su identidad global y se registran en la actividad antes de escoger cómo entregar el documento.

Se agrega `POST /api/institution/activities/{id}/participants` con `{studentIds:[UUID]}` (1–100, sin duplicados). Requiere `CREDENTIAL_CREATE`, `STUDENT_VIEW`, organización activa y consentimiento vigente. Crea solo matrículas académicas; repetir el registro es seguro, no duplica estudiantes/matrículas ni crea credenciales. Se bloquean actividad/consentimientos durante la operación; estudiantes ajenos, retirados y actividades archivadas se rechazan. No se elimina ninguna matrícula al omitir un estudiante de una selección posterior. Sin migraciones: reutiliza AcademicRecord.

La última pantalla ofrece exactamente dos modos existentes: `GENERATED` (formato genérico con nombre, actividad, logo, colores, fecha y QR) y `ATTACHED` (PDF terminado cargado manualmente para cada destinatario). El recorrido envía `templateVersionId:null`, sin editores Word/IA ni catálogo de diseños. Los datos adicionales son opcionales y se aplican solo a la generación. Los contratos anteriores de plantillas y documentos emitidos se conservan.

Se retiran la guía introductoria, el indicador de cinco pasos y la guía numerada de emisión en este recorrido. Se mantienen revisión del archivo, firma cuando corresponda y confirmación de emisión. Los archivos adjuntos conservan su contenido; los certificados automáticos se personalizan por estudiante.
