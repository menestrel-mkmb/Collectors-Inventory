-- Collector Inventory MVP initial schema

CREATE TABLE "collection_types" (
  "id" SERIAL NOT NULL,
  "name" TEXT NOT NULL,
  "description" TEXT,
  "created_at" TIMESTAMPTZ(3) NOT NULL DEFAULT CURRENT_TIMESTAMP,
  "updated_at" TIMESTAMPTZ(3) NOT NULL DEFAULT CURRENT_TIMESTAMP,
  CONSTRAINT "collection_types_pkey" PRIMARY KEY ("id")
);
CREATE UNIQUE INDEX "collection_types_name_key" ON "collection_types"("name");

CREATE TABLE "field_definitions" (
  "id" SERIAL NOT NULL,
  "collection_type_id" INTEGER NOT NULL,
  "name" TEXT NOT NULL,
  "field_type" TEXT NOT NULL,
  "required" BOOLEAN NOT NULL DEFAULT false,
  "options" JSONB,
  "default_value" JSONB,
  "position" INTEGER NOT NULL DEFAULT 0,
  "is_system" BOOLEAN NOT NULL DEFAULT false,
  "system_key" TEXT,
  "created_at" TIMESTAMPTZ(3) NOT NULL DEFAULT CURRENT_TIMESTAMP,
  "updated_at" TIMESTAMPTZ(3) NOT NULL DEFAULT CURRENT_TIMESTAMP,
  CONSTRAINT "field_definitions_pkey" PRIMARY KEY ("id"),
  CONSTRAINT "field_definitions_field_type_check" CHECK ("field_type" IN ('text','textarea','integer','decimal','date','boolean','select','tags','url')),
  CONSTRAINT "field_definitions_system_key_check" CHECK ("system_key" IS NULL OR "system_key" IN ('name','conservation'))
);
CREATE UNIQUE INDEX "field_definitions_collection_type_id_name_key" ON "field_definitions"("collection_type_id", "name");
CREATE INDEX "field_definitions_collection_type_id_position_id_idx" ON "field_definitions"("collection_type_id", "position", "id");
ALTER TABLE "field_definitions" ADD CONSTRAINT "field_definitions_collection_type_id_fkey" FOREIGN KEY ("collection_type_id") REFERENCES "collection_types"("id") ON DELETE CASCADE ON UPDATE CASCADE;

CREATE TABLE "collection_image_views" (
  "id" SERIAL NOT NULL,
  "collection_type_id" INTEGER NOT NULL,
  "name" TEXT NOT NULL,
  "position" INTEGER NOT NULL DEFAULT 0,
  "created_at" TIMESTAMPTZ(3) NOT NULL DEFAULT CURRENT_TIMESTAMP,
  CONSTRAINT "collection_image_views_pkey" PRIMARY KEY ("id")
);
CREATE UNIQUE INDEX "collection_image_views_collection_type_id_name_key" ON "collection_image_views"("collection_type_id", "name");
CREATE INDEX "collection_image_views_collection_type_id_position_id_idx" ON "collection_image_views"("collection_type_id", "position", "id");
ALTER TABLE "collection_image_views" ADD CONSTRAINT "collection_image_views_collection_type_id_fkey" FOREIGN KEY ("collection_type_id") REFERENCES "collection_types"("id") ON DELETE CASCADE ON UPDATE CASCADE;

CREATE TABLE "items" (
  "id" SERIAL NOT NULL,
  "collection_type_id" INTEGER NOT NULL,
  "name" TEXT NOT NULL,
  "quantity" INTEGER NOT NULL DEFAULT 1,
  "custom_data" JSONB NOT NULL DEFAULT '{}'::jsonb,
  "created_at" TIMESTAMPTZ(3) NOT NULL DEFAULT CURRENT_TIMESTAMP,
  "updated_at" TIMESTAMPTZ(3) NOT NULL DEFAULT CURRENT_TIMESTAMP,
  CONSTRAINT "items_pkey" PRIMARY KEY ("id"),
  CONSTRAINT "items_quantity_check" CHECK ("quantity" >= 1)
);
CREATE INDEX "items_collection_type_id_created_at_id_idx" ON "items"("collection_type_id", "created_at" DESC, "id" DESC);
CREATE INDEX "items_collection_type_id_name_idx" ON "items"("collection_type_id", "name");
CREATE INDEX "items_custom_data_gin_idx" ON "items" USING GIN ("custom_data" jsonb_path_ops);
ALTER TABLE "items" ADD CONSTRAINT "items_collection_type_id_fkey" FOREIGN KEY ("collection_type_id") REFERENCES "collection_types"("id") ON DELETE RESTRICT ON UPDATE CASCADE;

CREATE TABLE "item_images" (
  "id" SERIAL NOT NULL,
  "item_id" INTEGER NOT NULL,
  "image_view_id" INTEGER NOT NULL,
  "file_path" TEXT NOT NULL,
  "mime_type" TEXT NOT NULL,
  "size_bytes" INTEGER NOT NULL,
  "created_at" TIMESTAMPTZ(3) NOT NULL DEFAULT CURRENT_TIMESTAMP,
  CONSTRAINT "item_images_pkey" PRIMARY KEY ("id")
);
CREATE UNIQUE INDEX "item_images_file_path_key" ON "item_images"("file_path");
CREATE UNIQUE INDEX "item_images_item_id_image_view_id_key" ON "item_images"("item_id", "image_view_id");
CREATE INDEX "item_images_item_id_idx" ON "item_images"("item_id");
ALTER TABLE "item_images" ADD CONSTRAINT "item_images_item_id_fkey" FOREIGN KEY ("item_id") REFERENCES "items"("id") ON DELETE CASCADE ON UPDATE CASCADE;
ALTER TABLE "item_images" ADD CONSTRAINT "item_images_image_view_id_fkey" FOREIGN KEY ("image_view_id") REFERENCES "collection_image_views"("id") ON DELETE RESTRICT ON UPDATE CASCADE;

CREATE TABLE "tags" (
  "id" SERIAL NOT NULL,
  "name" TEXT NOT NULL,
  "created_at" TIMESTAMPTZ(3) NOT NULL DEFAULT CURRENT_TIMESTAMP,
  CONSTRAINT "tags_pkey" PRIMARY KEY ("id")
);
CREATE INDEX "tags_name_idx" ON "tags"("name");
CREATE UNIQUE INDEX "tags_name_lower_key" ON "tags"(LOWER("name"));

CREATE TABLE "item_tags" (
  "item_id" INTEGER NOT NULL,
  "tag_id" INTEGER NOT NULL,
  CONSTRAINT "item_tags_pkey" PRIMARY KEY ("item_id", "tag_id")
);
CREATE INDEX "item_tags_tag_id_item_id_idx" ON "item_tags"("tag_id", "item_id");
ALTER TABLE "item_tags" ADD CONSTRAINT "item_tags_item_id_fkey" FOREIGN KEY ("item_id") REFERENCES "items"("id") ON DELETE CASCADE ON UPDATE CASCADE;
ALTER TABLE "item_tags" ADD CONSTRAINT "item_tags_tag_id_fkey" FOREIGN KEY ("tag_id") REFERENCES "tags"("id") ON DELETE CASCADE ON UPDATE CASCADE;
