import 'package:dio/dio.dart';
import 'package:flutter/foundation.dart';

import 'api.dart';

String? credentialShareToken(String raw) {
  var value = raw.trim();
  if (value.startsWith('SHARE-')) value = value.substring(6);
  if (!RegExp(r'^[A-Za-z0-9_-]{43}$').hasMatch(value)) {
    final uri = Uri.tryParse(value);
    if (uri == null ||
        !{'https', 'http'}.contains(uri.scheme) ||
        uri.path != '/shared-credentials' ||
        uri.userInfo.isNotEmpty) {
      return null;
    }
    try {
      value = Uri.splitQueryString(uri.fragment)['token'] ?? '';
    } on FormatException {
      return null;
    }
  }
  return RegExp(r'^[A-Za-z0-9_-]{43}$').hasMatch(value) ? value : null;
}

String credentialShareUrl(String server, String token) {
  if (credentialShareToken(token) != token) {
    throw const InputError('El enlace recibido no es válido.');
  }
  return '${validateApiUrl(server).origin}/shared-credentials#token=$token';
}

class CredentialSelection {
  final Map<String, Map<String, dynamic>> _items = {};
  List<Map<String, dynamic>> get items => List.unmodifiable(_items.values);
  bool contains(String id) => _items.containsKey(id);
  void remove(String id) => _items.remove(id);
  void clear() => _items.clear();
  void add(Iterable<Map<String, dynamic>> values) {
    final next = {..._items};
    for (final value in values) {
      final id = value['credentialId'];
      if (id is! String || id.isEmpty) {
        throw const InputError('Documento no válido.');
      }
      next[id] = Map<String, dynamic>.unmodifiable({
        'credentialId': id,
        'title': value['title'],
        'organization': value['organization'],
        'holderName': value['holderName'],
        'credentialType': value['credentialType'],
        'status': value['status'],
        'issuedAt': value['issuedAt'],
      });
    }
    if (next.length > 200) {
      throw const InputError(
        'Puedes seleccionar hasta 200 documentos por QR. Reduce la selección.',
      );
    }
    _items
      ..clear()
      ..addAll(next);
  }
}

extension CredentialSharingApi on AcademicApi {
  Future<List<Map<String, dynamic>>> selectCredentials(
    Map<String, dynamic> filter,
  ) async => ((await dio.post<List<dynamic>>(
    '/api/me/credential-shares/selection',
    data: filter,
  )).data!).map((row) => Map<String, dynamic>.from(row as Map)).toList();
  Future<Map<String, dynamic>> sharedCredentials(
    String token, {
    CancelToken? cancel,
  }) async => (await dio.post<Map<String, dynamic>>(
    '/api/public/credential-shares/view',
    data: {'token': token},
    cancelToken: cancel,
  )).data!;
  Future<Uint8List> sharedDocument(String token, String id) async {
    final cancel = CancelToken();
    final response = await dio.post<List<int>>(
      '/api/public/credential-shares/documents/${Uri.encodeComponent(id)}',
      data: {'token': token},
      options: Options(responseType: ResponseType.bytes),
      cancelToken: cancel,
      onReceiveProgress: (received, total) {
        if (received > 11 * 1024 * 1024 || total > 11 * 1024 * 1024) {
          cancel.cancel();
        }
      },
    );
    final bytes = Uint8List.fromList(response.data!);
    if (bytes.length < 5 ||
        bytes.length > 11 * 1024 * 1024 ||
        String.fromCharCodes(bytes.take(4)) != '%PDF') {
      throw const InputError('El archivo recibido no es un PDF válido.');
    }
    return bytes;
  }
}
