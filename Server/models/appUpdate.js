const mongoose = require("mongoose");

const appReleaseSchema = new mongoose.Schema(
    {
        versionCode: {
            type: Number,
            required: true,
            unique: true,
            min: 1
        },

        versionName: {
            type: String,
            required: true,
            trim: true
        },

        apkUrl: {
            type: String,
            required: true,
            trim: true
        },

        apkFileName: {
            type: String,
            required: true,
            default: "LearnFlow.apk"
        },

        apkSize: {
            type: Number,
            required: true,
            min: 1
        },

        sha256: {
            type: String,
            required: true,
            trim: true
        },

        releaseNotes: {
            type: String,
            default: "Performance improvements and bug fixes"
        },

        isMandatory: {
            type: Boolean,
            default: false
        },

        publishedAt: {
            type: Date,
            default: null
        }
    },
    {
        timestamps: true
    }
);

module.exports = mongoose.model("appUpdates", appReleaseSchema);