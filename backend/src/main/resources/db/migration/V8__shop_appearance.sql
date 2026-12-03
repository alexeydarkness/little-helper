ALTER TABLE users ADD COLUMN active_frame_id VARCHAR(40) DEFAULT 'frame_default' NOT NULL REFERENCES shop_items(id);
ALTER TABLE users ADD COLUMN active_background_id VARCHAR(40) DEFAULT 'bg_default' NOT NULL REFERENCES shop_items(id);
