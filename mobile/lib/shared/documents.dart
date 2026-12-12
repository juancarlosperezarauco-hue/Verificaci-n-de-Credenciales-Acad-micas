import 'package:flutter/services.dart';
import 'package:material_ui/material_ui.dart';
import 'package:dio/dio.dart';

import '../core/api.dart';

class NativeDocuments {
  static const channel = MethodChannel('bo.edu.uagrm.credentials/documents');
  static void requirePdf(Uint8List bytes) {
    if (bytes.length < 5 ||
        bytes.length > 11 * 1024 * 1024 ||
        String.fromCharCodes(bytes.take(4)) != '%PDF') {
      throw const InputError('El archivo recibido no es un PDF válido.');
    }
  }

  static Future<bool> saveBytes(Uint8List bytes, String name) async {
    requirePdf(bytes);
    return await channel.invokeMethod<bool>('savePdf', {
          'bytes': bytes,
          'name': name.endsWith('.pdf') ? name : '$name.pdf',
        }) ??
        false;
  }

  static Future<NativeFile?> pick({bool images = false}) async {
    final value = await channel.invokeMapMethod<String, dynamic>('pickFile', {
      'images': images,
    });
    if (value == null) return null;
    final bytes = value['bytes'] as Uint8List;
    if (bytes.isEmpty || bytes.length > 5 * 1024 * 1024) {
      throw const InputError('El archivo debe tener hasta 5 MiB.');
    }
    return NativeFile(value['name'] as String, bytes);
  }

  static Future<void> upload(
    AcademicApi api,
    String path, {
    bool images = false,
  }) async {
    final file = await pick(images: images);
    if (file == null) return;
    await api.dio.post<void>(
      path,
      data: FormData.fromMap({'file': file.part()}),
    );
  }

  static Future<void> preview(
    BuildContext context,
    AcademicApi api,
    String path,
    String name,
  ) async {
    final cancel = CancelToken();
    final response = await api.dio.get<List<int>>(
      path,
      options: Options(responseType: ResponseType.bytes),
      cancelToken: cancel,
      onReceiveProgress: (received, total) {
        if (received > 11 * 1024 * 1024 || total > 11 * 1024 * 1024) {
          cancel.cancel();
        }
      },
    );
    final bytes = Uint8List.fromList(response.data!);
    if (bytes.length > 11 * 1024 * 1024) {
      throw const InputError('El archivo supera el tamaño permitido.');
    }
    if (!context.mounted) return;
    if (bytes.length >= 4 && String.fromCharCodes(bytes.take(4)) == '%PDF') {
      await channel.invokeMethod<bool>('savePdf', {
        'bytes': bytes,
        'name': name.endsWith('.pdf') ? name : '$name.pdf',
      });
      return;
    }
    await showDialog<void>(
      context: context,
      builder: (context) => AlertDialog(
        title: Text(name),
        content: InteractiveViewer(
          child: Image.memory(
            bytes,
            cacheWidth: 1600,
            errorBuilder: (_, _, _) =>
                const Text('No se pudo mostrar esta imagen.'),
          ),
        ),
        actions: [
          TextButton(
            onPressed: () => Navigator.pop(context),
            child: const Text('Cerrar'),
          ),
        ],
      ),
    );
  }

  static Future<bool> save(
    AcademicApi api,
    String id,
    String code, {
    bool institution = false,
  }) async {
    final bytes = await api.document(id, institution: institution);
    return await channel.invokeMethod<bool>('savePdf', {
          'bytes': bytes,
          'name': 'credencial-$code.pdf',
        }) ??
        false;
  }
}

class NativeFile {
  final String name;
  final Uint8List bytes;
  const NativeFile(this.name, this.bytes);
  MultipartFile part() {
    String type;
    if (bytes.length >= 4 && String.fromCharCodes(bytes.take(4)) == '%PDF') {
      type = 'application/pdf';
    } else if (bytes.length >= 8 &&
        bytes[0] == 137 &&
        String.fromCharCodes(bytes.skip(1).take(3)) == 'PNG') {
      type = 'image/png';
    } else if (bytes.length >= 3 &&
        bytes[0] == 255 &&
        bytes[1] == 216 &&
        bytes[2] == 255) {
      type = 'image/jpeg';
    } else {
      throw const InputError('Selecciona un archivo PDF, JPEG o PNG válido.');
    }
    return MultipartFile.fromBytes(
      bytes,
      filename: name,
      contentType: DioMediaType.parse(type),
    );
  }
}
