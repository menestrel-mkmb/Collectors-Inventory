import { Injectable, Logger, OnModuleInit } from '@nestjs/common';
import {
  CreateBucketCommand,
  DeleteObjectCommand,
  DeleteObjectsCommand,
  GetObjectCommand,
  HeadBucketCommand,
  PutObjectCommand,
  S3Client,
} from '@aws-sdk/client-s3';
import { Readable } from 'node:stream';

function isNotFoundError(error: unknown): boolean {
  const err = error as { name?: string; Code?: string; $metadata?: { httpStatusCode?: number } };
  return (
    err?.name === 'NotFound' ||
    err?.name === 'NoSuchKey' ||
    err?.Code === 'NoSuchKey' ||
    err?.$metadata?.httpStatusCode === 404
  );
}

@Injectable()
export class StorageService implements OnModuleInit {
  private readonly logger = new Logger(StorageService.name);
  readonly bucket: string;
  private readonly client: S3Client;

  constructor() {
    this.bucket = process.env.S3_BUCKET || 'item-images';
    this.client = new S3Client({
      endpoint: process.env.S3_ENDPOINT || 'http://storage:9000',
      region: process.env.S3_REGION || 'us-east-1',
      forcePathStyle: true,
      credentials: {
        accessKeyId: process.env.S3_ACCESS_KEY || 'minioadmin',
        secretAccessKey: process.env.S3_SECRET_KEY || 'minioadmin',
      },
    });
  }

  async onModuleInit(): Promise<void> {
    const maxAttempts = 20;
    for (let attempt = 1; attempt <= maxAttempts; attempt += 1) {
      try {
        await this.ensureBucket();
        this.logger.log(`Bucket "${this.bucket}" disponível no storage.`);
        return;
      } catch (error) {
        const message = error instanceof Error ? error.message : String(error);
        this.logger.warn(`Storage indisponível (tentativa ${attempt}/${maxAttempts}): ${message}`);
        if (attempt === maxAttempts) throw error;
        await new Promise((resolve) => setTimeout(resolve, 1000));
      }
    }
  }

  async ensureBucket(): Promise<void> {
    try {
      await this.client.send(new HeadBucketCommand({ Bucket: this.bucket }));
    } catch (error) {
      if (!isNotFoundError(error)) throw error;
      await this.client.send(new CreateBucketCommand({ Bucket: this.bucket }));
    }
  }

  async putObject(key: string, body: Buffer, contentType: string): Promise<void> {
    await this.client.send(
      new PutObjectCommand({
        Bucket: this.bucket,
        Key: key,
        Body: body,
        ContentType: contentType,
      }),
    );
  }

  async getObjectStream(
    key: string,
  ): Promise<{ body: Readable; contentLength?: number; contentType?: string; etag?: string }> {
    const result = await this.client.send(
      new GetObjectCommand({ Bucket: this.bucket, Key: key }),
    );
    if (!result.Body) {
      throw Object.assign(new Error('Objeto vazio no storage.'), { name: 'NoSuchKey' });
    }
    return {
      body: result.Body as Readable,
      contentLength: result.ContentLength,
      contentType: result.ContentType,
      etag: result.ETag,
    };
  }

  async deleteObject(key: string): Promise<void> {
    try {
      await this.client.send(new DeleteObjectCommand({ Bucket: this.bucket, Key: key }));
    } catch (error) {
      if (isNotFoundError(error)) return;
      throw error;
    }
  }

  async deleteObjects(
    keys: string[],
  ): Promise<{ deleted: number; failed: number; failedKeys: string[] }> {
    if (keys.length === 0) return { deleted: 0, failed: 0, failedKeys: [] };
    let deleted = 0;
    let failed = 0;
    const failedKeys: string[] = [];
    for (let i = 0; i < keys.length; i += 1000) {
      const chunk = keys.slice(i, i + 1000);
      try {
        const result = await this.client.send(
          new DeleteObjectsCommand({
            Bucket: this.bucket,
            Delete: { Objects: chunk.map((Key) => ({ Key })), Quiet: false },
          }),
        );
        deleted += result.Deleted?.length ?? 0;
        if (result.Errors && result.Errors.length > 0) {
          failed += result.Errors.length;
          const errorKeys = result.Errors.map((item) => item.Key).filter(
            (key): key is string => typeof key === 'string',
          );
          failedKeys.push(...errorKeys);
          if (failedKeys.length < result.Errors.length) {
            failedKeys.push(...chunk.slice(0, result.Errors.length - errorKeys.length));
          }
          this.logger.warn(
            `Falha ao remover ${result.Errors.length} objeto(s) do bucket: ${errorKeys.slice(0, 20).join(', ') || result.Errors[0]?.Code || 'erro'}`,
          );
        }
      } catch (error) {
        failed += chunk.length;
        failedKeys.push(...chunk);
        const message = error instanceof Error ? error.message : String(error);
        this.logger.warn(
          `Falha ao remover ${chunk.length} objeto(s) do bucket (${chunk.slice(0, 20).join(', ')}): ${message}`,
        );
      }
    }
    return { deleted, failed, failedKeys };
  }

  async headBucket(timeoutMs = 2000): Promise<boolean> {
    try {
      await this.client.send(new HeadBucketCommand({ Bucket: this.bucket }), {
        abortSignal: AbortSignal.timeout(timeoutMs),
      });
      return true;
    } catch {
      return false;
    }
  }
}
