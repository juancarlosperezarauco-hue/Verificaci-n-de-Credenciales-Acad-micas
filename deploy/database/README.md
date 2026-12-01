# Roles de PostgreSQL en el servidor existente

Esta transición no sustituye Flyway. Conserva V1–V23, el usuario administrativo y
los datos. La aplicación se conecta como `credentials_app`; Flyway utiliza
`credentials_migrator`, propietario del esquema y sus objetos. El runtime carece
de DDL, tablas temporales, TRUNCATE, propiedad, pertenencia a otros roles y acceso
al historial de Flyway. Las tablas nuevas del migrador reciben DML para el runtime.

1. Hacer respaldo cifrado de base/archivos/claves y ensayar la restauración.
2. Preparar imágenes y reversión. Detener brevemente las escrituras del backend.
3. Ejecutar como operador del host:

   ```bash
   python3 scripts/configure-database-roles.py \
     --container credenciales-aws-private-postgres-1 --database credentials \
     --admin credentials --env-file /etc/credenciales/database-roles.env \
     --backup-verified
   ```

4. Añadir ese archivo con `--env-file` y `compose.database-roles.yml` como último
   overlay a la configuración privada y, si existe, a la demo universitaria.
   Recrear únicamente backend/frontend, validar readiness, ingreso y escritura.
5. Guardar una copia cifrada del nuevo archivo junto con las claves operativas.

Los scripts oficiales de inicio y cierre de demo conservan automáticamente la
separación si el archivo existe; rechazan permisos distintos de 0600 y enlaces
simbólicos. No hay contraseñas en argumentos ni salida. Repetir la transición
preserva los secretos y no borra objetos. No ejecutar el ensayo de roles sobre un
cluster compartido: crea un clon y utiliza roles globales de ese cluster.

Si el backend nuevo no arranca, volver a las imágenes anteriores y al Compose
privado anterior sin el overlay; la cuenta administrativa sigue disponible para
reversión. No eliminar roles ni reasignar objetos a ciegas. Un rollback no requiere
borrar tablas ni restaurar datos sobre escrituras nuevas.
