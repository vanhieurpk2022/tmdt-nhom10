import api from "./api";
import type { CartResponse } from "./CartService";
import type { CategoryMeta } from "./ProductService";

export interface FactoryItem {
    id: number;
    name: string;
    address: string;
    description: string;
    factoryStatus: "ACTIVE" | "INACTIVE" | "SUSPENDED" | string;
    productCount: number;
    avatarUrl: string | null;
    bannerUrl: string | null;
    galleryImages: string[];
    minPrice?: number | null;
    maxPrice?: number | null;
    customServiceFee?: number | null;
}
interface ApiResponse<T> {
    status: number;
    message: string;
    data: T;
}

export interface RegisterFactoryRequest {
    name: string;
    address: string;
    accountHolder: string;
    accountNumber: string;
    shopPhone: string;
    fullNameRepre: string;
    identity: string;
    typeFactory: number;
    licenseUrl?: string;
    cosmeticLicenseUrl?: string;
    tccsDocUrl?: string;
    originInvoiceUrl?: string;
    brandAuthorizationUrl?: string;
}

export interface ScentProductFromDb {
    id: number;
    name: string;
    description: string;
    mixingPricePerMl: number;
    mixingStockMl: number;
    factoryId: number;
    factoryName: string;
    tier?: number | null;
}

export interface CreateCustomScentPayload {
    factoryId: number;
    name?: string;
    bottleType: string;
    labelDesign: string;
    totalVolumeMl: number;
    price: number;
    customNote?: string;
    quantity: number;
    items: {
        productId: number;
        scentName?: string;
        percentage: number;
        volumeMl: number;
    }[];
}

export interface CustomScentOrderResult {
    productId: number;
    productMilId: number;
    productCustomId: number;
    name: string;
    price: number;
    quantity: number;
}

export interface CustomScentCardItem {
    id: number;
    productCustomId?: number | null;
    name: string;
    ingredientsText: string;
    factoryId?: number | null;
    factoryName: string;
    creatorName: string;
    price: number;
    imageUrl: string;
    totalSold: number;
    reviewCount: number;
    averageRating: number;
}

export interface CustomScentShowcaseData {
    topSelling: CustomScentCardItem[];
    userCreations: CustomScentCardItem[];
}

export interface CustomScentDetailItem {
    productId: number;
    productName: string;
    volumeMl: number;
    percentage: number;
    price: number | null;
    mixingPricePerMl: number | null;
}

export interface CustomScentDetailData {
    id: number;
    productId?: number | null;
    name: string;
    factoryId: number | null;
    factoryName: string;
    bottleType: string;
    labelDesign: string;
    totalVolumeMl: number;
    price: number;
    notes: string;
    creatorName: string;
    items: CustomScentDetailItem[];
}

export interface BottleSampleItem {
    id: number;
    imageUrl: string;
    isCustomSample: boolean;
    isThumbnail: boolean;
    productId?: number | null;
    productName?: string | null;
    uploadedAt?: string;
}

export interface CustomScentQuote {
    price: number;
    stockQuantity: number;
    ingredientCost: number;
    bottleFee: number;
    serviceFee: number;
}

export const FactoryApiService = {
    quoteCustom: async (payload: CreateCustomScentPayload): Promise<CustomScentQuote> => {
        const res = await api.post<ApiResponse<CustomScentQuote>>("/custom-scent/quote", payload);
        return res.data.data;
    },
    /** Lấy danh sách tất cả xưởng đối tác */
    getAllFactories: async (): Promise<FactoryItem[]> => {
        const res = await api.get<ApiResponse<FactoryItem[]>>("/factories");
        return res.data.data;
    },

    /** Lấy danh sách mùi hương tinh dầu thực tế của xưởng từ CSDL */
    getScentsByFactory: async (factoryId: number): Promise<ScentProductFromDb[]> => {
        const res = await api.get<ApiResponse<ScentProductFromDb[]>>(`/custom-scent/factories/${factoryId}/scents`);
        return res.data.data;
    },

    /** Lấy chi tiết một xưởng theo ID */
    getFactoryDetail: async (id: number | string): Promise<FactoryItem> => {
        const res = await api.get<ApiResponse<FactoryItem>>(`/factories/${id}`);
        return res.data.data;
    },

    getFactoryCategories: async (id: number | string): Promise<CategoryMeta[]> => {
        const res = await api.get<ApiResponse<CategoryMeta[]>>(`/factories/${id}/categories`);
        return res.data.data;
    },

    /** Đăng kí người bán dạng có Multifile*/
    regsiterFactory: async (
        request: RegisterFactoryRequest
    ): Promise<ApiResponse<void>> => {
        const res = await api.post<ApiResponse<void>>(
            "/factories/register",
            request
        );

        return res.data;
    },

    /** Tạo đơn công thức phối hương để chuẩn bị mua ngay */
    createCustomProduct: async (payload: CreateCustomScentPayload): Promise<CustomScentOrderResult> => {
        const res = await api.post<ApiResponse<CustomScentOrderResult>>("/custom-scent/create", payload);
        return res.data.data;
    },

    /** Thêm công thức phối hương trực tiếp vào giỏ hàng của user */
    addCustomScentToCart: async (payload: CreateCustomScentPayload): Promise<CartResponse> => {
        const res = await api.post<ApiResponse<CartResponse>>("/custom-scent/add-to-cart", payload);
        return res.data.data;
    },

    /** Lấy dữ liệu showcase cho trang tùy chỉnh */
    getCustomScentShowcase: async (): Promise<CustomScentShowcaseData> => {
        const res = await api.get<ApiResponse<CustomScentShowcaseData>>("/custom-scent/showcase");
        return res.data.data;
    },

    /** Lấy chi tiết công thức sản phẩm custom theo ID */
    getCustomScentDetail: async (id: number | string): Promise<CustomScentDetailData> => {
        const res = await api.get<ApiResponse<CustomScentDetailData>>(`/custom-scent/${id}`);
        return res.data.data;
    },

    /** Lấy danh sách chai mẫu gợi ý từ xưởng */
    getBottleSamples: async (): Promise<BottleSampleItem[]> => {
        const res = await api.get<ApiResponse<BottleSampleItem[]>>("/custom-scent/bottle-samples");
        return res.data.data;
    },
};
